package com.smartmess.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

@Component
@ConfigurationProperties(prefix = "app.menu-intelligence")
@Getter
@Setter
public class MenuIntelligenceProperties {

    private int dishRatingThreshold = 5;

    private int overallCommentThreshold = 5;

    /*
     * Minimum distinct menu occurrences required before a menu
     * combination is offered to the AI model.
     */
    private int combinationMinMenuOccurrences = 2;

    /*
     * Minimum distinct feedback submissions required before a menu
     * combination is offered to the AI model.
     */
    private int combinationMinFeedbackSubmissions = 5;
}
