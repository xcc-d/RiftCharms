package com.xcc.riftcharms.tag;

import com.xcc.riftcharms.RiftCharms;
import com.xcc.riftcharms.curio.ItemEffects;
import com.xcc.riftcharms.data.AttributeOperation;
import com.xcc.riftcharms.data.ConditionTrigger;
import com.xcc.riftcharms.data.RuleType;
import com.xcc.riftcharms.data.ThresholdEffect;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * 统一效果运行时管理：把当前生效的标签阈值效果与饰品专属效果转换为属性修饰/条件触发/规则判定
 * （design D3.3、D9.3、D9.5、D14，roadmap P0-T04 / P0-T13）。
 *
 * <p>所有效果均由当前装备/标签计数派生，不持久化；来源变化、死亡或退出时立即清理。
 * 规则类效果采用统一聚合判定，禁用类规则优先级最高，后续接入自动触发类效果前必须先查询统一规则门控。
 */
public final class ThresholdEffectManager {

    private static final String MODIFIER_PREFIX = "riftcharms:threshold/";
    private static final Map<UUID, PlayerState> STATES = new ConcurrentHashMap<>();

    private ThresholdEffectManager() {
    }

    /** 统一来源的效果条目；sourceKey 在标签阈值与饰品专属两个来源间保持唯一。 */
    private record ActiveEffect(String sourceKey, ThresholdEffect effect) {
    }

    /** 汇总玩家当前全部来源的生效效果（标签阈值 + 饰品专属）。 */
    private static List<ActiveEffect> activeEffects(ServerPlayer player) {
        List<ActiveEffect> active = new ArrayList<>();
        for (TagThresholds.ActiveEffect threshold : TagThresholds.activeEffects(player)) {
            active.add(new ActiveEffect(threshold.sourceKey(), threshold.effect()));
        }
        for (ItemEffects.ActiveEffect item : ItemEffects.activeEffects(player)) {
            active.add(new ActiveEffect(item.sourceKey(), item.effect()));
        }
        for (com.xcc.riftcharms.affix.PassiveEffects.ActiveEffect passive
                : com.xcc.riftcharms.affix.PassiveEffects.activeEffects(player)) {
            active.add(new ActiveEffect(passive.sourceKey(), passive.effect()));
        }
        for (com.xcc.riftcharms.affix.TalentEffects.ActiveEffect talent
                : com.xcc.riftcharms.affix.TalentEffects.activeEffects(player)) {
            active.add(new ActiveEffect(talent.sourceKey(), talent.effect()));
        }
        return active;
    }

    private record AppliedModifier(ResourceLocation attributeId, AttributeModifier modifier) {
    }

    private record TempModifier(ResourceLocation attributeId, AttributeModifier modifier, long expireTick) {
    }

    private record DesiredModifier(ResourceLocation attributeId, Attribute attribute, AttributeModifier modifier) {
    }

    private static final class PlayerState {
        private final Map<String, AppliedModifier> permanent = new HashMap<>();
        private final Map<String, TempModifier> temporary = new HashMap<>();
    }

    /**
     * 按玩家当前生效效果重新对齐常驻属性修饰，并清理已失效的条件修饰。
     * 由标签计数重算入口在装备变化、登录/重生、维度切换与定时校验时调用。
     */
    public static void reconcile(ServerPlayer player) {
        List<ActiveEffect> active = activeEffects(player);
        PlayerState state = STATES.computeIfAbsent(player.getUUID(), ignored -> new PlayerState());

        Map<String, DesiredModifier> desired = new LinkedHashMap<>();
        Map<String, ThresholdEffect.Condition> activeConditions = new HashMap<>();
        int ruleMask = 0;

        for (ActiveEffect activeEffect : active) {
            ThresholdEffect effect = activeEffect.effect();
            if (effect instanceof ThresholdEffect.Attribute attributeEffect) {
                Attribute attribute = resolveAttribute(attributeEffect.attribute());
                if (attribute == null) {
                    continue;
                }
                AttributeModifier modifier = createModifier(activeEffect.sourceKey(), "attribute",
                        attributeEffect.amount(), attributeEffect.operation());
                desired.put(activeEffect.sourceKey(), new DesiredModifier(
                        attributeEffect.attribute(), attribute, modifier));
            } else if (effect instanceof ThresholdEffect.Condition conditionEffect) {
                activeConditions.put(activeEffect.sourceKey(), conditionEffect);
            } else if (effect instanceof ThresholdEffect.Rule ruleEffect) {
                ruleMask |= 1 << ruleEffect.rule().ordinal();
            }
        }

        // 移除不再达阈值的常驻修饰
        Iterator<Map.Entry<String, AppliedModifier>> permanentIterator = state.permanent.entrySet().iterator();
        while (permanentIterator.hasNext()) {
            Map.Entry<String, AppliedModifier> entry = permanentIterator.next();
            if (!desired.containsKey(entry.getKey())) {
                removeModifier(player, entry.getValue().attributeId(), entry.getValue().modifier().getId());
                permanentIterator.remove();
            }
        }

        // 应用或更新常驻修饰
        for (Map.Entry<String, DesiredModifier> entry : desired.entrySet()) {
            String sourceKey = entry.getKey();
            DesiredModifier target = entry.getValue();
            AppliedModifier previous = state.permanent.get(sourceKey);
            if (previous != null && !previous.attributeId().equals(target.attributeId())) {
                removeModifier(player, previous.attributeId(), previous.modifier().getId());
            }
            AttributeInstance instance = player.getAttribute(target.attribute());
            if (instance == null) {
                continue;
            }
            AttributeModifier current = instance.getModifier(target.modifier().getId());
            if (current != null && (current.getAmount() != target.modifier().getAmount()
                    || current.getOperation() != target.modifier().getOperation())) {
                instance.removeModifier(current);
                current = null;
            }
            if (current == null) {
                instance.addTransientModifier(target.modifier());
                RiftCharms.LOGGER.debug("Applied threshold modifier {} for {}",
                        target.modifier().getName(), player.getGameProfile().getName());
            }
            state.permanent.put(sourceKey, new AppliedModifier(target.attributeId(), target.modifier()));
        }

        // 清理失效的条件临时修饰
        Iterator<Map.Entry<String, TempModifier>> tempIterator = state.temporary.entrySet().iterator();
        while (tempIterator.hasNext()) {
            Map.Entry<String, TempModifier> entry = tempIterator.next();
            TempModifier temp = entry.getValue();
            ThresholdEffect.Condition condition = activeConditions.get(entry.getKey());
            boolean stillValid = condition != null && condition.attribute().equals(temp.attributeId())
                    && condition.amount() == temp.modifier().getAmount()
                    && condition.operation().operation() == temp.modifier().getOperation();
            if (!stillValid) {
                removeModifier(player, temp.attributeId(), temp.modifier().getId());
                tempIterator.remove();
            } else {
                ensureTempPresent(player, temp);
            }
        }

        if (state.permanent.isEmpty() && state.temporary.isEmpty()) {
            STATES.remove(player.getUUID(), state);
        }
        TagRuleSync.sync(player, ruleMask);
    }

    /** 玩家受到伤害后触发所有生效的 {@code on_damaged} 条件效果。 */
    public static void triggerOnDamaged(ServerPlayer player) {
        List<ActiveEffect> active = activeEffects(player);
        if (active.isEmpty()) {
            return;
        }
        long gameTime = player.level().getGameTime();
        PlayerState state = STATES.computeIfAbsent(player.getUUID(), ignored -> new PlayerState());
        for (ActiveEffect activeEffect : active) {
            if (!(activeEffect.effect() instanceof ThresholdEffect.Condition condition)
                    || condition.trigger() != ConditionTrigger.ON_DAMAGED) {
                continue;
            }
            Attribute attribute = resolveAttribute(condition.attribute());
            if (attribute == null) {
                continue;
            }
            String sourceKey = activeEffect.sourceKey();
            AttributeModifier modifier = createModifier(sourceKey, "condition", condition.amount(),
                    condition.operation());
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance == null) {
                continue;
            }
            TempModifier previous = state.temporary.get(sourceKey);
            if (previous != null) {
                removeModifier(player, previous.attributeId(), previous.modifier().getId());
            }
            AttributeModifier existing = instance.getModifier(modifier.getId());
            if (existing != null) {
                instance.removeModifier(existing);
            }
            instance.addTransientModifier(modifier);
            state.temporary.put(sourceKey, new TempModifier(condition.attribute(), modifier,
                    gameTime + condition.durationTicks()));
            RiftCharms.LOGGER.debug("Triggered threshold condition {} for {} (expires at tick {})",
                    modifier.getName(), player.getGameProfile().getName(), gameTime + condition.durationTicks());
        }
    }

    /** 查询玩家当前是否生效某条规则（聚合标签阈值与饰品专属全部来源；禁用类规则取并集）。 */
    public static boolean hasRule(ServerPlayer player, RuleType ruleType) {
        for (ActiveEffect activeEffect : activeEffects(player)) {
            if (activeEffect.effect() instanceof ThresholdEffect.Rule rule && rule.rule() == ruleType) {
                return true;
            }
        }
        return false;
    }

    /** 计算玩家当前受到的伤害倍率（多个来源的 DAMAGE_TAKEN_MULTIPLIER 相乘）。 */
    public static double damageTakenMultiplier(ServerPlayer player) {
        double multiplier = 1.0;
        for (ActiveEffect activeEffect : activeEffects(player)) {
            if (activeEffect.effect() instanceof ThresholdEffect.Rule rule
                    && rule.rule() == RuleType.DAMAGE_TAKEN_MULTIPLIER && rule.amount() > 0.0) {
                multiplier *= rule.amount();
            }
        }
        return multiplier;
    }

    /** 服务端每 tick 清理过期的条件临时修饰。 */
    public static void pruneExpired(MinecraftServer server) {
        if (STATES.isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PlayerState state = STATES.get(player.getUUID());
            if (state == null || state.temporary.isEmpty()) {
                continue;
            }
            long gameTime = player.level().getGameTime();
            Iterator<Map.Entry<String, TempModifier>> iterator = state.temporary.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, TempModifier> entry = iterator.next();
                TempModifier temp = entry.getValue();
                if (temp.expireTick() <= gameTime) {
                    removeModifier(player, temp.attributeId(), temp.modifier().getId());
                    iterator.remove();
                }
            }
            if (state.permanent.isEmpty() && state.temporary.isEmpty()) {
                STATES.remove(player.getUUID(), state);
            }
        }
    }

    /** 死亡/退出时清理该玩家的全部效果状态并从实体属性上移除修饰。 */
    public static void clear(ServerPlayer player) {
        PlayerState state = STATES.remove(player.getUUID());
        if (state == null) {
            return;
        }
        for (AppliedModifier applied : state.permanent.values()) {
            removeModifier(player, applied.attributeId(), applied.modifier().getId());
        }
        for (TempModifier temp : state.temporary.values()) {
            removeModifier(player, temp.attributeId(), temp.modifier().getId());
        }
    }

    private static Attribute resolveAttribute(ResourceLocation attributeId) {
        Attribute attribute = BuiltInRegistries.ATTRIBUTE.get(attributeId);
        if (attribute == null) {
            RiftCharms.LOGGER.warn("Unknown attribute in tag threshold config: {}", attributeId);
        }
        return attribute;
    }

    private static AttributeModifier createModifier(String sourceKey, String suffix, double amount,
                                                    AttributeOperation operation) {
        String key = sourceKey + "/" + suffix;
        UUID id = UUID.nameUUIDFromBytes((MODIFIER_PREFIX + key).getBytes(StandardCharsets.UTF_8));
        return new AttributeModifier(id, MODIFIER_PREFIX + key, amount, operation.operation());
    }

    private static void ensureTempPresent(ServerPlayer player, TempModifier temp) {
        Attribute attribute = resolveAttribute(temp.attributeId());
        if (attribute == null) {
            return;
        }
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(temp.modifier().getId());
        if (existing == null) {
            instance.addTransientModifier(temp.modifier());
        } else if (existing.getAmount() != temp.modifier().getAmount()
                || existing.getOperation() != temp.modifier().getOperation()) {
            instance.removeModifier(existing);
            instance.addTransientModifier(temp.modifier());
        }
    }

    private static void removeModifier(ServerPlayer player, ResourceLocation attributeId, UUID modifierId) {
        Attribute attribute = BuiltInRegistries.ATTRIBUTE.get(attributeId);
        if (attribute == null) {
            return;
        }
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(modifierId);
        if (existing != null) {
            instance.removeModifier(existing);
        }
    }
}
