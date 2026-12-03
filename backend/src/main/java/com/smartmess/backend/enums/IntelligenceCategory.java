package com.smartmess.backend.enums;

/**
 * The independent intelligence categories produced by a menu
 * intelligence analysis run.
 *
 * Each category maintains its own eligibility, status and skip
 * reason. One category being ineligible never prevents another
 * category from being analysed.
 */
public enum IntelligenceCategory {

    DISH,

    OVERALL_MEAL,

    MENU_COMBINATION
}
