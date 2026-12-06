package com.smartmess.backend.service.intelligence.combination;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;

/**
 * Parses the persisted dish snapshot of a combination suggestion.
 *
 * <p>The snapshot is stored as JSON text. It holds the canonical
 * primary pair and the original Sabji slot roles, which are not the
 * same thing.
 *
 * <p>A snapshot that cannot be parsed never fails the response. The
 * raw JSON is still returned, and the parsed slot roles are reported
 * as unavailable, so the owner is never shown a wrong role.
 */
@Component
public class CombinationDishSnapshotParser {

    private static final Logger log =
            LoggerFactory.getLogger(CombinationDishSnapshotParser.class);

    private static final String ORIGINAL_SLOTS = "originalSlots";
    private static final String SABJI_ONE = "SABJI_ONE";
    private static final String SABJI_TWO = "SABJI_TWO";
    private static final String DISH_ID = "dishId";
    private static final String DISH_NAME = "dishName";

    private final ObjectMapper objectMapper;

    public CombinationDishSnapshotParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Parses the original slot roles of a snapshot.
     *
     * @param snapshot the stored JSON snapshot
     * @return the original slot roles, or null when they are not
     *         available
     */
    public MenuCombinationSuggestionResponse.OriginalSlotRoles
            parseOriginalSlots(String snapshot) {

        if (snapshot == null || snapshot.isBlank()) {
            return null;
        }

        try {

            JsonNode root = objectMapper.readTree(snapshot);

            JsonNode originalSlots = root.get(ORIGINAL_SLOTS);

            if (originalSlots == null || !originalSlots.isObject()) {
                return null;
            }

            return new MenuCombinationSuggestionResponse.OriginalSlotRoles(
                    parseSlot(originalSlots.get(SABJI_ONE)),
                    parseSlot(originalSlots.get(SABJI_TWO))
            );

        } catch (JsonProcessingException exception) {

            /*
             * A snapshot that cannot be read must never break the
             * response. The raw value is still returned.
             */
            log.warn(
                    "A combination dish snapshot could not be parsed. "
                            + "The original slot roles are reported as "
                            + "unavailable.",
                    exception
            );

            return null;
        }
    }

    private MenuCombinationSuggestionResponse.SlotDish parseSlot(
            JsonNode slot) {

        if (slot == null || !slot.isObject()) {
            return null;
        }

        JsonNode dishId = slot.get(DISH_ID);
        JsonNode dishName = slot.get(DISH_NAME);

        Long parsedDishId = null;

        if (dishId != null && dishId.isNumber()) {
            parsedDishId = dishId.longValue();
        }

        String parsedDishName = null;

        if (dishName != null && dishName.isTextual()) {
            parsedDishName = dishName.textValue();
        }

        if (parsedDishId == null && parsedDishName == null) {
            return null;
        }

        return new MenuCombinationSuggestionResponse.SlotDish(
                parsedDishId,
                parsedDishName
        );
    }
}
