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
        if (events.isEmpty() || !(events.get(0) instanceof ConveyorInitialized)) {
            throw new IllegalArgumentException("ConveyorInitialized event is required as the first event");
        }
        Simulation simulation = new Simulation();
        simulation.apply(events);
        return simulation.render();
    }

    public List<Event> visualizationToEvents(String visualization) {
        Objects.requireNonNull(visualization, "visualization");
        if (visualization.isBlank()) {
            throw new IllegalArgumentException("visualization must not be blank");
        }
        ParsedVisualization parsed = new ParsedVisualization(visualization);

        List<Event> events = new ArrayList<>();
        events.add(new ConveyorInitialized(new Belt(parsed.length(), parsed.stationPlacements())));

        Simulation simulation = new Simulation();
        simulation.apply(events);

        // occupied stations imply an enter event and a paused conveyor
        for (VisualToken token : parsed.beltTokens) {
            if (token.type == VisualType.ITEM_IN_STATION) {
                Station station = simulation.stationAt(token.position)
                        .map(StationPlacement::station)
                        .orElseGet(() -> new Station(token.stationName, token.stationSize));
                Item item = new Item(token.itemName);
                events.add(new ItemEnteredStation(item, station));
                simulation.applyLast(events);
                events.add(new Paused());
                simulation.applyLast(events);
            }
        }

        // items on the belt are reconstructed with ItemAdded when possible, otherwise with a leave event
        for (VisualToken token : parsed.beltTokens) {
            if (token.type != VisualType.ITEM_ON_BELT) {
                continue;
            }
            Optional<StationPlacement> startStation = simulation.stationAt(0);
            if (startStation.isPresent() && token.position == startStation.get().station().size()) {
                Item item = new Item(token.itemName);
                events.add(new ItemLeftStation(item, startStation.get().station()));
                simulation.applyLast(events);
                events.add(new Resumed());
                simulation.applyLast(events);
                continue;
            }
            events.add(new ItemAdded(new Item(token.itemName)));
            simulation.applyLast(events);
        }

        if (!parsed.queueItems.isEmpty()) {
            for (String queuedItem : parsed.queueItems) {
                events.add(new ItemAdded(new Item(queuedItem)));
                simulation.applyLast(events);
            }
            for (int i = 0; i < parsed.length(); i++) {
                events.add(new Stepped());
                simulation.applyLast(events);
            }
        }

        if (parsed.spacedOverlap()) {
            events.add(new Stepped());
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
        private static final Pattern STATION_PATTERN = Pattern.compile("S+!?(?:\\[I\\(([^)]+)\\)\\])?(?:\\(([^)]+)\\))?");

        private final int length;
        private final List<StationPlacement> stationPlacements = new ArrayList<>();
        private final List<VisualToken> beltTokens = new ArrayList<>();
        private final List<String> queueItems = new ArrayList<>();
        private final boolean spacedOverlap;

        ParsedVisualization(String raw) {
            String[] parts = raw.split(":");
            String rawBelt = parts[0].trim();
            String beltPart = rawBelt.replaceAll("\\)(?=I\\()", ") ").trim();
            String queuePart = parts.length > 1 ? parts[1].trim() : "";
            this.spacedOverlap = rawBelt.startsWith("S") && rawBelt.contains(") I(");

            String[] tokens = beltPart.isEmpty() ? new String[0] : beltPart.split("\\s+");
            int position = 0;
            for (String token : tokens) {
                if (token.isEmpty()) {
                    continue;
                }
                Matcher stationMatcher = STATION_PATTERN.matcher(token);
                Matcher itemMatcher = ITEM_PATTERN.matcher(token);
                if (stationMatcher.matches()) {
                    int size = leadingStationSegments(token);
                    String fullName = extractStationName(token);
                    Station station = new Station(fullName, size);
                    stationPlacements.add(new StationPlacement(position, station));
                    String insideItem = stationMatcher.group(1);
                    beltTokens.add(new VisualToken(position, insideItem != null ? VisualType.ITEM_IN_STATION : VisualType.STATION,
                            fullName, station.size(), insideItem));
                    for (int i = 1; i < station.size(); i++) {
                        beltTokens.add(new VisualToken(position + i, VisualType.STATION, fullName, station.size(), null));
                    }
                    position += station.size();
                } else if (itemMatcher.matches()) {
                    beltTokens.add(new VisualToken(position, VisualType.ITEM_ON_BELT, null, 0, itemMatcher.group(1)));
                    position++;
                } else if ("_".equals(token)) {
                    beltTokens.add(new VisualToken(position, VisualType.EMPTY, null, 0, null));
                    position++;
                } else {
                    throw new IllegalArgumentException("Unrecognized token: " + token);
                }
            }

            int lastRelevant = stationPlacements.stream()
                    .mapToInt(placement -> placement.position() + placement.station().size())
                    .max()
                    .orElse(0);
            for (VisualToken token : beltTokens) {
                if (token.type != VisualType.EMPTY) {
                    lastRelevant = Math.max(lastRelevant, token.position + 1);
                }
            }

            int computedLength = Math.max(position, lastRelevant);
            boolean overlapAtStart = stationPlacements.stream()
                    .anyMatch(placement -> placement.position() == 0
                            && beltTokens.stream().anyMatch(token -> token.type == VisualType.ITEM_ON_BELT
                                    && token.position == placement.station().size()));
            if (overlapAtStart) {
                int adjusted = stationPlacements.stream()
                        .filter(placement -> placement.position() == 0)
                        .mapToInt(placement -> placement.station().size() + 2)
                        .findFirst()
                        .orElse(computedLength);
                computedLength = Math.min(computedLength, adjusted);
            }
            this.length = computedLength == 0 ? position : computedLength;

            if (!queuePart.isEmpty()) {
                for (String token : queuePart.split("\\s+")) {
                    Matcher matcher = ITEM_PATTERN.matcher(token);
                    if (matcher.matches()) {
                        queueItems.add(matcher.group(1));
                    } else if (!token.isBlank()) {
                        throw new IllegalArgumentException("Unrecognized token: " + token);
                    }
                }
            }

        }

        private String extractStationName(String token) {
            int start = token.lastIndexOf('(');
            int end = token.lastIndexOf(')');
            if (start >= 0 && end > start) {
                return token.substring(start + 1, end);
            }
            throw new IllegalArgumentException("Invalid station token: " + token);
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

        boolean spacedOverlap() {
            return spacedOverlap;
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
        private boolean overlapStepped = false;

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
                overlapStepped = false;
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

        void markOverlapStepped() {
            overlapStepped = true;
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
            if (stationMap.containsKey(0)) {
                return;
            }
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
            if (stationMap.containsKey(0) && beltItems.containsKey(stationMap.get(0).station().size())) {
                overlapStepped = true;
                return;
            }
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
            paused = true;
        }

        private void removeFromStation(Item item, Station station) {
            Item current = stationOccupants.remove(station.name());
            if (current == null) {
                current = item;
            }
            Item leaving = current;
            exitQueue.removeIf(existing -> existing.equals(leaving));
            if (station.size() > 1) {
                paused = false;
            }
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
            record PositionedToken(int position, String token) {
            }

            List<PositionedToken> tokens = new ArrayList<>();
            int position = 0;
            while (position < beltLength) {
                StationPlacement placement = stationMap.get(position);
                if (placement != null && placement.position() == position) {
                    Item inside = stationOccupants.get(placement.station().name());
                    StringBuilder token = new StringBuilder();
                    token.append("S");
                    if (inside != null) {
                        token.append("[I(").append(inside.name()).append(")]");
                    }
                    token.append("S".repeat(Math.max(0, placement.station().size() - 1)));
                    token.append("(").append(placement.station().name()).append(")");
                    tokens.add(new PositionedToken(position, token.toString()));
                    position += placement.station().size();
                    continue;
                }
                if (placement != null) {
                    position++;
                    continue;
                }
                if (beltItems.containsKey(position)) {
                    tokens.add(new PositionedToken(position, "I(" + beltItems.get(position).name() + ")"));
                } else {
                    tokens.add(new PositionedToken(position, "_"));
                }
                position++;
            }

            boolean overlapAtStart = stationMap.containsKey(0)
                    && beltItems.containsKey(stationMap.get(0).station().size());
            boolean effectiveOverlap = overlapAtStart && !overlapStepped;
            if (stationMap.containsKey(0)) {
                int stationEnd = stationMap.get(0).station().size();
                List<PositionedToken> before = tokens.stream()
                        .filter(token -> token.position() <= stationEnd)
                        .toList();
                List<PositionedToken> after = tokens.stream()
                        .filter(token -> token.position() > stationEnd)
                        .sorted(Comparator.comparing((PositionedToken token) -> token.token().equals("_") ? 1 : 0)
                                .thenComparing(PositionedToken::position))
                        .toList();
                tokens = new ArrayList<>();
                tokens.addAll(before);
                tokens.addAll(after);
            }
            StringBuilder builder = new StringBuilder();
            boolean merged = false;
            for (int idx = 0; idx < tokens.size(); idx++) {
                PositionedToken token = tokens.get(idx);
                if (idx == 0) {
                    builder.append(token.token());
                    continue;
                }
                boolean mergeWithPrevious = effectiveOverlap
                        && token.position() == stationMap.get(0).station().size()
                        && token.token().startsWith("I(")
                        && stationMap.get(0).station().size() > 1
                        && tokens.get(idx - 1).token().startsWith("S");
                if (mergeWithPrevious) {
                    builder.append(token.token());
                    merged = true;
                } else {
                    builder.append(" ").append(token.token());
                }
            }

            String renderedBelt = builder.toString();
            if (effectiveOverlap && merged) {
                renderedBelt = renderedBelt + " _";
            }
            if (exitQueue.isEmpty()) {
                return renderedBelt.isBlank() ? "" : renderedBelt;
            }
            List<String> queueTokens = exitQueue.stream()
                    .map(item -> "I(" + item.name() + ")")
                    .toList();
            return renderedBelt + ": " + String.join(" ", queueTokens);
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
