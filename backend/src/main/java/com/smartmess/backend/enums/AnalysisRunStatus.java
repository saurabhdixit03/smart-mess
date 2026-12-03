package com.smartmess.backend.enums;

public enum AnalysisRunStatus {

    IN_PROGRESS,

    SUCCESS,

    /**
     * The run completed, but none of the intelligence categories had
     * sufficient evidence. The period is eligible for reanalysis when
     * new feedback becomes available.
     */
    INSUFFICIENT_DATA,

    FAILED
}