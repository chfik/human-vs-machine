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

import static org.junit.jupiter.api.Assertions.assertEquals;

class VisualizationConverterTest {

    private final VisualizationConverter converter = new VisualizationConverter();

    @Test
    void rendersEmptyBelt() {
        List<Event> events = List.of(new ConveyorInitialized(new Belt(3, List.of())));
        assertEquals("_ _ _", converter.eventsToVisualization(events));
    }

    @Test
    void rendersAddedItem() {
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of())),
                new ItemAdded(new Item("a"))
        );
        assertEquals("I(a) _ _", converter.eventsToVisualization(events));
    }

    @Test
    void rendersStations() {
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of(new StationPlacement(0, new Station("s", 3)))))
        );
        assertEquals("SSS(s)", converter.eventsToVisualization(events));
    }

    @Test
    void handlesSteppingAndQueue() {
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of())),
                new ItemAdded(new Item("a")),
                new Stepped(),
                new Stepped(),
                new Stepped()
        );
        assertEquals("_ _ _: I(a)", converter.eventsToVisualization(events));
    }

    @Test
    void rendersStationsAndItems() {
        Station station = new Station("s", 1);
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(3, List.of(new StationPlacement(0, station)))),
                new ItemAdded(new Item("a"))
        );
        assertEquals("S(s) I(a) _", converter.eventsToVisualization(events));
    }

    @Test
    void complexScenario() {
        Station s1 = new Station("s1", 1);
        Station s2 = new Station("s2", 2);
        List<Event> events = List.of(
                new ConveyorInitialized(new Belt(4, List.of(
                        new StationPlacement(1, s1),
                        new StationPlacement(2, s2)
                ))),
                new ItemAdded(new Item("i1")),
                new Stepped(),
                new ItemEnteredStation(new Item("i1"), s1),
                new Paused(),
                new ItemAdded(new Item("i2")),
                new ItemLeftStation(new Item("i1"), s1),
                new Resumed(),
                new Stepped(),
                new ItemEnteredStation(new Item("i2"), s1),
                new ItemEnteredStation(new Item("i1"), s2),
                new Paused(),
                new ItemLeftStation(new Item("i2"), s1),
                new ItemLeftStation(new Item("i1"), s2),
                new Resumed(),
                new Stepped(),
                new ItemEnteredStation(new Item("i2"), s2),
                new Paused(),
                new ItemLeftStation(new Item("i2"), s2),
                new Resumed(),
                new Stepped()
        );

        assertEquals("_ S(s1) SS(s2): I(i2) I(i1)", converter.eventsToVisualization(events));
    }

    @Test
    void roundTripsVisualization() {
        String visualization = "I(i2) S[I(i1)](s1) SS(s2)";
        List<Event> events = converter.visualizationToEvents(visualization);
        String rendered = converter.eventsToVisualization(events);
        assertEquals(visualization, rendered);
    }
}
