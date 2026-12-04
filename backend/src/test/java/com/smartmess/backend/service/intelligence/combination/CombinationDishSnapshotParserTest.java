package com.smartmess.backend.service.intelligence.combination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartmess.backend.dto.response.ai.MenuCombinationSuggestionResponse;

class CombinationDishSnapshotParserTest {

    private CombinationDishSnapshotParser parser;

    @BeforeEach
    void setUp() {
        parser = new CombinationDishSnapshotParser(new ObjectMapper());
    }

    @Test
    void shouldParseTheOriginalSlotRoles() {

        MenuCombinationSuggestionResponse.OriginalSlotRoles roles =
                parser.parseOriginalSlots("""
                        {
                          "combinationKey": "LUNCH|12|34",
                          "canonicalPair": [
                            {"dishId": 12, "dishName": "Aloo Gobi"},
                            {"dishId": 34, "dishName": "Paneer Masala"}
                          ],
                          "originalSlots": {
                            "SABJI_ONE": {"dishId": 34, "dishName": "Paneer Masala"},
                            "SABJI_TWO": {"dishId": 12, "dishName": "Aloo Gobi"}
                          }
                        }
                        """);

        assertNotNull(roles);

        /*
         * The original slot roles are the observed order, which is not
         * the canonical sorted order.
         */
        assertEquals(34L, roles.sabjiOne().dishId());
        assertEquals("Paneer Masala", roles.sabjiOne().dishName());
        assertEquals(12L, roles.sabjiTwo().dishId());
        assertEquals("Aloo Gobi", roles.sabjiTwo().dishName());
    }

    @Test
    void shouldReturnNullForAnUnreadableSnapshot() {

        assertNull(parser.parseOriginalSlots("{not valid json"));
    }

    @Test
    void shouldReturnNullForABlankSnapshot() {

        assertNull(parser.parseOriginalSlots(null));
        assertNull(parser.parseOriginalSlots("   "));
    }

    @Test
    void shouldReturnNullWhenTheSnapshotHasNoOriginalSlots() {

        assertNull(parser.parseOriginalSlots("""
                {
                  "combinationKey": "LUNCH|12|34"
                }
                """));
    }

    @Test
    void shouldReportAnUnavailableSlotAsNull() {

        MenuCombinationSuggestionResponse.OriginalSlotRoles roles =
                parser.parseOriginalSlots("""
                        {
                          "originalSlots": {
                            "SABJI_ONE": {"dishId": 34, "dishName": "Paneer Masala"}
                          }
                        }
                        """);

        assertNotNull(roles);
        assertEquals(34L, roles.sabjiOne().dishId());
        assertNull(roles.sabjiTwo());
    }
}
