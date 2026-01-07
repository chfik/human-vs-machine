package com.kata.conveyor;

import com.kata.conveyor.Domain.Belt;
import com.kata.conveyor.Domain.ConveyorInitialized;
import com.kata.conveyor.Domain.Event;
import com.kata.conveyor.Domain.Item;
import com.kata.conveyor.Domain.ItemAdded;
import com.kata.conveyor.Domain.ItemEnteredStation;
import com.kata.conveyor.Domain.ItemLeftStation;
import com.kata.conveyor.Domain.Paused;
import com.kata.conveyor.Domain.Resumed;
import com.kata.conveyor.Domain.Station;
import com.kata.conveyor.Domain.StationPlacement;
import com.kata.conveyor.Domain.Stepped;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class VisualizationConverterTest {

    private final VisualizationConverter converter = new VisualizationConverter();

    @Test
    void singleEmptyCell_roundTrip() {
        List<Event> events = List.of(new ConveyorInitialized(new Belt(1, List.of())));
        String visualization = converter.eventsToVisualization(events);
        assertEquals("_", visualization);

        List<Event> parsed = converter.visualizationToEvents(visualization);
        assertEquals(events, parsed);
    }

    @Test
    void stepping_moves_items_and_queue() {
        List<Event> events1 = List.of(
                new ConveyorInitialized(new Belt(3, List.of())),
                new ItemAdded(new Item("a")),
                new Stepped(),
                new Stepped()
        );
        assertEquals("_ _ I(a)", converter.eventsToVisualization(events1));

        List<Event> events2 = List.of(
                new ConveyorInitialized(new Belt(3, List.of())),
                new ItemAdded(new Item("a")),
                new Stepped(),
                new Stepped(),
                new Stepped()
        );
        assertEquals("_ _ _: I(a)", converter.eventsToVisualization(events2));

        List<Event> events3 = List.of(
                new ConveyorInitialized(new Belt(3, List.of())),
                new ItemAdded(new Item("a")),
                new Stepped(),
                new ItemAdded(new Item("b")),
                new Stepped(),
                new Stepped(),
                new Stepped()
        );
        assertEquals("_ _ _: I(b) I(a)", converter.eventsToVisualization(events3));
    }

    @Test
    void station_enter_leave_overlap_and_step() {
        Item item = new Item("i");
        Station station = new Station("a", 2);
        List<Event> events1 = List.of(
                new ConveyorInitialized(new Belt(4, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item),
                new ItemEnteredStation(item, station),
                new ItemLeftStation(item, station)
        );
        assertEquals("SS(a)I(i) _ _", converter.eventsToVisualization(events1));

        List<Event> events2 = List.of(
                new ConveyorInitialized(new Belt(4, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item),
                new ItemEnteredStation(item, station),
                new ItemLeftStation(item, station),
                new Stepped()
        );
        assertEquals("SS(a) I(i) _", converter.eventsToVisualization(events2));
    }

    @Test
    void emptyBeltOfThree_roundTrip() {
        List<Event> events = List.of(new ConveyorInitialized(new Belt(3, List.of())));
        String visualization = converter.eventsToVisualization(events);
        assertEquals("_ _ _", visualization);

        List<Event> parsed = converter.visualizationToEvents(visualization);
        assertEquals(events, parsed);
    }

    @Test
    void station_processing_visualization_size1() {
        Station station = new Station("a", 1);
        Item item = new Item("i");
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(1, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item),
                new ItemEnteredStation(item, station)
        );
        assertEquals("S[I(i)](a)", converter.eventsToVisualization(events));
    }

    @Test
    void oneItemAdded_roundTrip() {
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of())),
                new ItemAdded(new Item("a"))
        );
        String visualization = converter.eventsToVisualization(events);
        assertEquals("I(a) _ _", visualization);

        List<Event> parsed = converter.visualizationToEvents(visualization);
        assertEquals(events, parsed);
    }

    @Test
    void oneStationSize1_roundTrip() {
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of(new StationPlacement(0, new Station("s", 1)))))
        );
        String visualization = converter.eventsToVisualization(events);
        assertEquals("S(s) _ _", visualization);

        List<Event> parsed = converter.visualizationToEvents(visualization);
        assertEquals(events, parsed);
    }

    @Test
    void oneStationSize3_roundTrip() {
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of(new StationPlacement(0, new Station("s", 3)))))
        );
        String visualization = converter.eventsToVisualization(events);
        assertEquals("SSS(s)", visualization);

        List<Event> parsed = converter.visualizationToEvents(visualization);
        assertEquals(events, parsed);
    }

    @Test
    void eventsToVisualization_nullInput_throwsNPE() {
        assertThrows(NullPointerException.class, () -> converter.eventsToVisualization(null));
    }

    @Test
    void eventsToVisualization_missingConveyorInitialized_throwsIAE() {
        List<Event> events = List.of();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> converter.eventsToVisualization(events));
        assertTrue(ex.getMessage().contains("ConveyorInitialized"));
    }

    @Test
    void visualizationToEvents_nullInput_throwsNPE() {
        assertThrows(NullPointerException.class, () -> converter.visualizationToEvents(null));
    }

    @Test
    void visualizationToEvents_blankInput_throwsIAE() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> converter.visualizationToEvents("   "));
        assertTrue(ex.getMessage().toLowerCase().contains("blank"));
    }

    @Test
    void visualizationToEvents_invalidToken_throwsIAE() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> converter.visualizationToEvents("_ X _"));
        assertTrue(ex.getMessage().contains("Unrecognized token"));
    }

    @Test
    void station_processing_visualization_size3() {
        Station station = new Station("a", 3);
        Item item = new Item("i");
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item),
                new ItemEnteredStation(item, station)
        );
        assertEquals("S[I(i)]SS(a)", converter.eventsToVisualization(events));
    }

    @Test
    void step_is_ignored_while_paused_and_then_resumes_after_leave() {
        Item item = new Item("i");
        Station station = new Station("a", 1);
        List<Event> paused = List.of(
                new ConveyorInitialized(new Belt(2, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item),
                new ItemEnteredStation(item, station),
                new Stepped() // should be ignored while paused
        );
        // still occupied, no movement
        assertEquals("S[I(i)](a) _", converter.eventsToVisualization(paused));

        List<Event> after = List.of(
                new ConveyorInitialized(new Belt(2, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item),
                new ItemEnteredStation(item, station),
                new ItemLeftStation(item, station),
                new Stepped()
        );
        // after leaving then stepping, the item should move into the last cell (there is only one cell for station so spaced form)
        assertEquals("S(a) I(i)", converter.eventsToVisualization(after));
    }

    @Test
    void itemAdded_is_ignored_when_station_starts_at_zero_until_enter_event() {
        Station station = new Station("a", 2);
        Item item = new Item("i");
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(4, List.of(new StationPlacement(0, station)))),
                new ItemAdded(item)
        );
        // Item is not placed automatically since station starts at 0
        assertEquals("SS(a) _ _", converter.eventsToVisualization(events));
    }

    @Test
    void parsing_mixed_items_and_stations_builds_expected_events() {
        // Using a slightly exotic station token with an optional '!' supported by the parser
        String viz = "I(a) SS!(s) I(b)";
        List<Event> events = converter.visualizationToEvents(viz);

        // Expect: length 4, station at position 1 size 2, items a at pos 0 and b at pos 3
        assertEquals(3, events.size());
        assertEquals(new ConveyorInitialized(new Belt(4, List.of(new StationPlacement(1, new Station("s", 2))))), events.get(0));
        assertEquals(new ItemAdded(new Item("a")), events.get(1));
        assertEquals(new ItemAdded(new Item("b")), events.get(2));
    }

    @Test
    void reverse_parsing_queue_only_snapshot() {
        String viz = "_ _ _: I(b) I(a)";
        List<Event> events = converter.visualizationToEvents(viz);

        // Expect: init length 3, then add b, add a, then 3 steps
        assertEquals(1 + 2 + 3, events.size());
        assertEquals(new ConveyorInitialized(new Belt(3, List.of())), events.get(0));
        assertEquals(new ItemAdded(new Item("b")), events.get(1));
        assertEquals(new ItemAdded(new Item("a")), events.get(2));
        assertTrue(events.get(3) instanceof Stepped);
        assertTrue(events.get(4) instanceof Stepped);
        assertTrue(events.get(5) instanceof Stepped);

        // Round-trip should match original visualization
        assertEquals(viz, converter.eventsToVisualization(events));
    }

    @Test
    void reverse_parsing_occupied_station_emits_enter_and_paused() {
        String viz = "S[I(i)](a) _";
        List<Event> events = converter.visualizationToEvents(viz);

        Station station = new Station("a", 1);
        Item item = new Item("i");
        assertEquals(3, events.size());
        assertEquals(new ConveyorInitialized(new Belt(2, List.of(new StationPlacement(0, station)))), events.get(0));
        assertEquals(new ItemEnteredStation(item, station), events.get(1));
        assertEquals(new Paused(), events.get(2));

        // Round-trip
        assertEquals(viz, converter.eventsToVisualization(events));
    }

    @Test
    void reverse_parsing_overlap_emits_leave_and_resumed() {
        String viz = "SS(a)I(i) _ _";
        List<Event> events = converter.visualizationToEvents(viz);

        Station station = new Station("a", 2);
        Item item = new Item("i");
        assertEquals(3, events.size());
        assertEquals(new ConveyorInitialized(new Belt(4, List.of(new StationPlacement(0, station)))), events.get(0));
        assertEquals(new ItemLeftStation(item, station), events.get(1));
        assertEquals(new Resumed(), events.get(2));

        // Round-trip
        assertEquals(viz, converter.eventsToVisualization(events));
    }

    @Test
    void reverse_roundtrip_spaced_after_overlap_case() {
        String viz = "SS(a) I(i) _";
        List<Event> events = converter.visualizationToEvents(viz);
        // We don't assert exact sequence (non-deterministic), but round-trip must equal
        assertEquals(viz, converter.eventsToVisualization(events));
    }

    @Test
    void complex_example_final_queue_rendering() {
        Station station1 = new Station("s1", 1);
        Station station2 = new Station("s2", 2);
        Belt belt = new Belt(4, List.of(
                new StationPlacement(1, station1),
                new StationPlacement(2, station2)
        ));
        Item item1 = new Item("i1");
        Item item2 = new Item("i2");

        List<Event> events = List.of(
                new ConveyorInitialized(belt),
                new ItemAdded(item1),
                new Stepped(),
                new ItemEnteredStation(item1, station1),
                new Paused(),
                new ItemAdded(item2),
                new ItemLeftStation(item1, station1),
                new Resumed(),
                new Stepped(),
                new ItemEnteredStation(item2, station1),
                new ItemEnteredStation(item1, station2),
                new Paused(),
                new ItemLeftStation(item2, station1),
                new ItemLeftStation(item1, station2),
                new Resumed(),
                new Stepped(),
                new ItemEnteredStation(item2, station2),
                new Paused(),
                new ItemLeftStation(item2, station2),
                new Resumed(),
                new Stepped()
        );

        assertEquals("_ S(s1) SS(s2): I(i2) I(i1)", converter.eventsToVisualization(events));
    }
}
