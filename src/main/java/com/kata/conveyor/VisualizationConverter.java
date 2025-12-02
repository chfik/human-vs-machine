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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bidirectional conversion between domain events and the textual visualization in {@code KATA.md}.
 */
public class VisualizationConverter {

    public String eventsToVisualization(List<Event> events) {
        Objects.requireNonNull(events, "events");
        Simulation simulation = new Simulation();
        simulation.apply(events);
        return simulation.render();
    }

    public List<Event> visualizationToEvents(String visualization) {
        Objects.requireNonNull(visualization, "visualization");
        ParsedVisualization parsed = new ParsedVisualization(visualization);

        List<Event> events = new ArrayList<>();
        events.add(new ConveyorInitialized(new Belt(parsed.length(), parsed.stationPlacements())));

        Simulation simulation = new Simulation();
        simulation.apply(events);

        // place belt items and station occupants directly
        for (VisualToken token : parsed.beltTokens) {
            if (token.type == VisualType.ITEM_ON_BELT) {
                events.add(new Domain.ItemPlacedOnBelt(new Item(token.itemName), token.position));
                simulation.applyLast(events);
            } else if (token.type == VisualType.ITEM_IN_STATION) {
                Station station = simulation.stationAt(token.position)
                        .map(StationPlacement::station)
                        .orElseGet(() -> new Station(token.stationName, token.stationSize));
                events.add(new Domain.StationLoaded(new Item(token.itemName), station));
                simulation.applyLast(events);
            }
        }

        // finally, enqueue items in order
        for (String queuedItem : parsed.queueItems) {
            events.add(new Domain.ItemQueued(new Item(queuedItem)));
            simulation.applyLast(events);
        }

        return events;
    }

    private enum VisualType {
        EMPTY,
        STATION,
        ITEM_ON_BELT,
        ITEM_IN_STATION
    }

    private record VisualToken(int position, VisualType type, String stationName, int stationSize, String itemName) {
    }

    private static class ParsedVisualization {
        private static final Pattern ITEM_PATTERN = Pattern.compile("I\\(([^)]+)\\)");
        private static final Pattern STATION_PATTERN = Pattern.compile("S+(?:\\[I\\(([^)]+)\\)\\])?(?:\\(([^)]+)\\))?");

        private final int length;
        private final List<StationPlacement> stationPlacements = new ArrayList<>();
        private final List<VisualToken> beltTokens = new ArrayList<>();
        private final List<String> queueItems = new ArrayList<>();

        ParsedVisualization(String raw) {
            String[] parts = raw.split(":");
            String beltPart = parts[0].trim();
            String queuePart = parts.length > 1 ? parts[1].trim() : "";

            String[] tokens = beltPart.isEmpty() ? new String[0] : beltPart.split("\\s+");
            int computedLength = tokens.length;
            int index = 0;
            while (index < tokens.length) {
                String token = tokens[index];
                Matcher stationMatcher = STATION_PATTERN.matcher(token);
                if (stationMatcher.matches()) {
                    List<String> stationTokens = new ArrayList<>();
                    stationTokens.add(token);
                    int start = index;
                    while (!token.contains(")")) {
                        index++;
                        token = tokens[index];
                        stationTokens.add(token);
                    }
                    String fullName = extractStationName(stationTokens.get(stationTokens.size() - 1));
                    int size = stationTokens.stream().mapToInt(this::leadingStationSegments).sum();
                    Station station = new Station(fullName, size);
                    stationPlacements.add(new StationPlacement(start, station));
                    computedLength = Math.max(computedLength, start + station.size());
                    String insideItem = extractItem(stationTokens.get(0));
                    beltTokens.add(new VisualToken(start, insideItem != null ? VisualType.ITEM_IN_STATION : VisualType.STATION,
                            fullName, station.size(), insideItem));
                    for (int i = 1; i < station.size(); i++) {
                        beltTokens.add(new VisualToken(start + i, VisualType.STATION, fullName, station.size(), null));
                    }
                    index++;
                    continue;
                }
                Matcher itemMatcher = ITEM_PATTERN.matcher(token);
                if (itemMatcher.matches()) {
                    beltTokens.add(new VisualToken(index, VisualType.ITEM_ON_BELT, null, 0, itemMatcher.group(1)));
                } else {
                    beltTokens.add(new VisualToken(index, VisualType.EMPTY, null, 0, null));
                }
                index++;
            }

            if (!queuePart.isEmpty()) {
                for (String token : queuePart.split("\\s+")) {
                    Matcher matcher = ITEM_PATTERN.matcher(token);
                    if (matcher.matches()) {
                        queueItems.add(matcher.group(1));
                    }
                }
            }

            this.length = computedLength;
        }

        private String extractStationName(String token) {
            int start = token.lastIndexOf('(');
            int end = token.lastIndexOf(')');
            if (start >= 0 && end > start) {
                return token.substring(start + 1, end);
            }
            throw new IllegalArgumentException("Invalid station token: " + token);
        }

        private String extractItem(String token) {
            Matcher matcher = ITEM_PATTERN.matcher(token);
            if (matcher.find()) {
                return matcher.group(1);
            }
            return null;
        }

        private int leadingStationSegments(String token) {
            int count = 0;
            for (char ch : token.toCharArray()) {
                if (ch == 'S') {
                    count++;
                } else {
                    break;
                }
            }
            return count;
        }

        int length() {
            return length;
        }

        List<StationPlacement> stationPlacements() {
            return stationPlacements;
        }
    }

    private static class Simulation {
        private int beltLength = 0;
        private final Map<Integer, StationPlacement> stationMap = new HashMap<>();
        private final Map<Integer, Item> beltItems = new HashMap<>();
        private final Map<String, Item> stationOccupants = new HashMap<>();
        private final Deque<Item> exitQueue = new ArrayDeque<>();
        private boolean paused = false;

        void apply(List<Event> events) {
            for (Event event : events) {
                apply(event);
            }
        }

        void applyLast(List<Event> events) {
            apply(events.get(events.size() - 1));
        }

        void apply(Event event) {
            if (event instanceof ConveyorInitialized initialized) {
                beltLength = initialized.belt().length();
                stationMap.clear();
                for (StationPlacement placement : initialized.belt().stations()) {
                    for (int offset = 0; offset < placement.station().size(); offset++) {
                        stationMap.put(placement.position() + offset, placement);
                    }
                }
                beltItems.clear();
                stationOccupants.clear();
                exitQueue.clear();
                paused = false;
            } else if (event instanceof ItemAdded added) {
                placeItemAtStart(added.item());
            } else if (event instanceof Stepped) {
                if (!paused) {
                    step();
                }
            } else if (event instanceof ItemEnteredStation entered) {
                placeInStation(entered.item(), entered.station());
            } else if (event instanceof ItemLeftStation left) {
                removeFromStation(left.item(), left.station());
            } else if (event instanceof Paused) {
                paused = true;
            } else if (event instanceof Resumed) {
                paused = false;
            } else if (event instanceof Domain.ItemPlacedOnBelt placed) {
                beltItems.put(placed.position(), placed.item());
            } else if (event instanceof Domain.StationLoaded loaded) {
                stationOccupants.put(loaded.station().name(), loaded.item());
            } else if (event instanceof Domain.ItemQueued queued) {
                exitQueue.removeIf(item -> item.equals(queued.item()));
                exitQueue.addFirst(queued.item());
            }
        }

        Optional<StationPlacement> stationAt(int position) {
            return Optional.ofNullable(stationMap.get(position));
        }

        boolean isItemAtPosition(int target) {
            return beltItems.containsKey(target);
        }

        boolean isItemOnBelt(String itemName) {
            return beltItems.values().stream().anyMatch(item -> item.name().equals(itemName));
        }

        private void placeItemAtStart(Item item) {
            int start = firstFreeNonStation();
            if (start >= 0) {
                beltItems.put(start, item);
            }
        }

        private int firstFreeNonStation() {
            for (int i = 0; i < beltLength; i++) {
                if (stationMap.containsKey(i)) {
                    continue;
                }
                if (!beltItems.containsKey(i)) {
                    return i;
                }
            }
            return -1;
        }

        private void step() {
            Map<Integer, Item> next = new HashMap<>();
            beltItems.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(Comparator.reverseOrder()))
                    .forEach(entry -> {
                        int candidate = entry.getKey() + 1;
                        if (candidate >= beltLength) {
                            exitQueue.addFirst(entry.getValue());
                            return;
                        }
                        if (!next.containsKey(candidate)) {
                            next.put(candidate, entry.getValue());
                        } else {
                            next.put(entry.getKey(), entry.getValue());
                        }
                    });
            beltItems.clear();
            beltItems.putAll(next);
        }

        private void placeInStation(Item item, Station station) {
            exitQueue.removeIf(existing -> existing.equals(item));
            stationOccupants.put(station.name(), item);
            beltItems.entrySet().removeIf(entry -> entry.getValue().equals(item));
        }

        private void removeFromStation(Item item, Station station) {
            Item current = stationOccupants.remove(station.name());
            if (current == null) {
                return;
            }
            exitQueue.removeIf(existing -> existing.equals(current));
            int start = stationMap.entrySet().stream()
                    .filter(entry -> entry.getValue().station().name().equals(station.name()))
                    .map(Map.Entry::getKey)
                    .min(Integer::compareTo)
                    .orElse(0);
            int target = start + station.size();
            while (target < beltLength && (stationMap.containsKey(target) || beltItems.containsKey(target))) {
                target++;
            }
            if (target >= beltLength) {
                exitQueue.addFirst(current);
            } else {
                beltItems.put(target, current);
            }
        }

        String render() {
            List<String> tokens = new ArrayList<>();
            for (int i = 0; i < beltLength; i++) {
                StationPlacement placement = stationMap.get(i);
                if (placement != null && placement.position() == i) {
                    Item inside = stationOccupants.get(placement.station().name());
                    StringBuilder token = new StringBuilder();
                    token.append("S");
                    if (inside != null) {
                        token.append("[I(").append(inside.name()).append(")]");
                    }
                    token.append("S".repeat(Math.max(0, placement.station().size() - 1)));
                    token.append("(").append(placement.station().name()).append(")");
                    tokens.add(token.toString());
                    i += placement.station().size() - 1;
                    continue;
                }
                if (placement != null) {
                    continue;
                }
                if (beltItems.containsKey(i)) {
                    tokens.add("I(" + beltItems.get(i).name() + ")");
                } else {
                    tokens.add("_");
                }
            }
            if (exitQueue.isEmpty()) {
                return String.join(" ", tokens);
            }
            List<String> queueTokens = exitQueue.stream()
                    .map(item -> "I(" + item.name() + ")")
                    .toList();
            return String.join(" ", tokens) + ": " + String.join(" ", queueTokens);
        }

        private int startOfStation(Station station) {
            return stationMap.entrySet().stream()
                    .filter(entry -> entry.getValue().station().name().equals(station.name()))
                    .map(Map.Entry::getKey)
                    .min(Integer::compareTo)
                    .orElse(0);
        }
    }
}
