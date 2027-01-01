package com.xcc.riftcharms.affix;

/**
 * 被动/主动技能装配操作的结果（供技能切换与命令共用，roadmap P0-T07 / P0-T14）。
 */
public enum SkillEquipResult {
    SUCCESS,
    ALREADY_EQUIPPED,
    NOT_EQUIPPED,
    UNKNOWN_ID,
    NOT_UNLOCKED,
    SLOTS_FULL,
    SAME_LEVEL_CONFLICT,
    /** 位于本模组地牢内，技能配置已锁定。 */
    LOCKED
}
