package com.kata.conveyor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class Domain {
    private Domain() {
    }

    public record Station(String name, int size) {
        public Station {
            if (size <= 0) {
                throw new IllegalArgumentException("Station size must be positive");
            }
            Objects.requireNonNull(name, "name");
        }
    }

    public record StationPlacement(int position, Station station) {
        public StationPlacement {
            if (position < 0) {
                throw new IllegalArgumentException("Position must be non-negative");
            }
            Objects.requireNonNull(station, "station");
        }
    }

    public record Belt(int length, List<StationPlacement> stations) {
        public Belt {
            if (length <= 0) {
                throw new IllegalArgumentException("Belt length must be positive");
            }
            Objects.requireNonNull(stations, "stations");
            stations = Collections.unmodifiableList(new ArrayList<>(stations));
        }
    }

    public record Item(String name) {
        public Item {
            Objects.requireNonNull(name, "name");
        }
    }

    public sealed interface Event permits ConveyorInitialized, ItemAdded, ItemEnteredStation, ItemLeftStation, Stepped, Paused, Resumed, ItemPlacedOnBelt, StationLoaded, ItemQueued {
    }

    public record ConveyorInitialized(Belt belt) implements Event {
        public ConveyorInitialized {
            Objects.requireNonNull(belt, "belt");
        }
    }

    public record ItemAdded(Item item) implements Event {
        public ItemAdded {
            Objects.requireNonNull(item, "item");
        }
    }

    public record ItemEnteredStation(Item item, Station station) implements Event {
        public ItemEnteredStation {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(station, "station");
        }
    }

    public record ItemLeftStation(Item item, Station station) implements Event {
        public ItemLeftStation {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(station, "station");
        }
    }

    public record Stepped() implements Event {
    }

    public record Paused() implements Event {
    }

    public record Resumed() implements Event {
    }

    public record ItemPlacedOnBelt(Item item, int position) implements Event {
        public ItemPlacedOnBelt {
            Objects.requireNonNull(item, "item");
            if (position < 0) {
                throw new IllegalArgumentException("Position must be non-negative");
            }
        }
    }

    public record StationLoaded(Item item, Station station) implements Event {
        public StationLoaded {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(station, "station");
        }
    }

    public record ItemQueued(Item item) implements Event {
        public ItemQueued {
            Objects.requireNonNull(item, "item");
        }
    }
}
