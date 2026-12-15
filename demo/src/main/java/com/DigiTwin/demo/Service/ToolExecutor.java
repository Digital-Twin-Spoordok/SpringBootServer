
package com.DigiTwin.demo.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

@Service
public class ToolExecutor {

    private static final int MAX_BATCH_SIZE = 100;

    public List<Map<String, Object>> processToolCalls(
            Map<String, Object> aiResponse) {

        List<Map<String, Object>> actions = new ArrayList<>();

        if (aiResponse == null ||
                !(aiResponse.get("message") instanceof Map)) {
            return actions;
        }

        Map<?, ?> message = (Map<?, ?>) aiResponse.get("message");
        Object callsValue = message.get("tool_calls");

        if (!(callsValue instanceof List)) {
            return actions;
        }

        List<?> calls = (List<?>) callsValue;

        for (Object callValue : calls) {

            if (!(callValue instanceof Map)) continue;

            Map<?, ?> call = (Map<?, ?>) callValue;
            Object functionValue = call.get("function");

            if (!(functionValue instanceof Map)) continue;

            Map<?, ?> function = (Map<?, ?>) functionValue;

            if (!(function.get("name") instanceof String)) continue;

            String name = (String) function.get("name");
            Object argsValue = function.get("arguments");

            System.out.println("========== TOOL DEBUG ==========");
            System.out.println("Toolnaam: " + name);
            System.out.println("Arguments type: " +
                (argsValue == null ? "null" : argsValue.getClass().getName()));
            System.out.println("Arguments inhoud: " + argsValue);
            System.out.println("================================");

            if (!(argsValue instanceof Map)) continue;

            Map<?, ?> args = (Map<?, ?>) argsValue;

            switch (name) {
                case "get_spoordok_context":
                case "calculate_scenario_metrics":
                case "validate_scenario":
                case "RetrieveEntities":
                    actions.add(simpleAction(name));
                    break;

                case "find_available_locations":
                    addFindLocations(args, actions);
                    break;

                case "zoom_to_location":
                    addZoom(args, actions);
                    break;

                case "place_building":
                    addBuilding(args, actions);
                    break;

                case "place_buildings":
                    addBuildingBatch(args, actions);
                    break;

                case "place_roads":
                    addRoadBatch(args, actions);
                    break;

                case "place_parks":
                    addParkBatch(args, actions);
                    break;

                case "place_parking_areas":
                    addParkingBatch(args, actions);
                    break;

                default:
                    System.err.println("Onbekende tool: " + name);
            }
        }

        System.out.println("ToolExecutor: " + actions.size() + " acties aangemaakt.");
        return actions;
    }

    // ==========================================
    // ALGEMENE HULPMETHODES
    // ==========================================

    private Map<String, Object> simpleAction(String type) {
        return Map.of("type", type);
    }

    private Map<String, Object> createAction(
            String type,
            Map<String, Object> parameters) {

        return Map.of(
            "type", type,
            "parameters", parameters
        );
    }

    private Double number(Object value) {
        if (!(value instanceof Number)) return null;

        double result = ((Number) value).doubleValue();
        return Double.isFinite(result) ? result : null;
    }

    private boolean validCoordinates(double longitude, double latitude) {
        return longitude >= -180 && longitude <= 180
            && latitude >= -90 && latitude <= 90;
    }

    private String stringValue(Object value, String fallback) {
        if (value instanceof String && !((String) value).trim().isEmpty()) {
            return (String) value;
        }
        return fallback;
    }

    private boolean validBatch(Object value) {
        return value instanceof List
            && ((List<?>) value).size() <= MAX_BATCH_SIZE;
    }

    // ==========================================
    // CAMERA
    // ==========================================

    private void addZoom(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Double lat = number(args.get("latitude"));
        Double lon = number(args.get("longitude"));
        Double height = number(args.get("height"));

        if (lat == null || lon == null || height == null) return;
        if (!validCoordinates(lon, lat)) return;
        if (height < 1 || height > 10000000) return;

        Map<String, Object> p = new HashMap<>();
        p.put("latitude", lat);
        p.put("longitude", lon);
        p.put("height", height);

        actions.add(createAction("zoom_to_location", p));
    }

    // ==========================================
    // GEBOUWEN
    // ==========================================

    private void addBuilding(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Object categoryValue = args.get("category");
        if (!(categoryValue instanceof String)) return;

        String category = ((String) categoryValue).toUpperCase();

        List<String> categories = List.of(
            "VRIJSTAAND_HUIS",
            "RIJTJESWONING",
            "APPARTEMENT",
            "BEDRIJFSGEBOUW"
        );

        if (!categories.contains(category)) return;

        Double lat = number(args.get("latitude"));
        Double lon = number(args.get("longitude"));
        Double width = number(args.get("width"));
        Double depth = number(args.get("depth"));
        Double height = number(args.get("height"));
        Double rotation = number(args.get("rotation"));

        if (lat == null || lon == null || width == null
                || depth == null || height == null) return;

        if (rotation == null) rotation = 0.0;

        if (!validCoordinates(lon, lat)) return;
        if (width <= 0 || width > 200) return;
        if (depth <= 0 || depth > 200) return;
        if (height <= 0 || height > 200) return;
        if (rotation < 0 || rotation >= 360) return;

        Map<String, Object> p = new HashMap<>();
        p.put("category", category);
        p.put("latitude", lat);
        p.put("longitude", lon);
        p.put("width", width);
        p.put("depth", depth);
        p.put("height", height);
        p.put("rotation", rotation);

        actions.add(createAction("place_building", p));
    }

    private void addBuildingBatch(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Object value = args.get("buildings");
        if (!validBatch(value)) return;

        List<?> buildings = (List<?>) value;
        int before = actions.size();

        for (Object item : buildings) {
            if (item instanceof Map) {
                addBuilding((Map<?, ?>) item, actions);
            }
        }

        logBatch("Gebouwen", buildings.size(), actions.size() - before);
    }

    // ==========================================
    // WEGEN
    // ==========================================

    private void addRoadBatch(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Object value = args.get("roads");
        if (!validBatch(value)) return;

        List<?> roads = (List<?>) value;
        int before = actions.size();

        for (Object item : roads) {
            if (!(item instanceof Map)) continue;

            Map<?, ?> road = (Map<?, ?>) item;

            Double startLon = number(road.get("startLongitude"));
            Double startLat = number(road.get("startLatitude"));
            Double endLon = number(road.get("endLongitude"));
            Double endLat = number(road.get("endLatitude"));
            Double width = number(road.get("width"));

            if (startLon == null || startLat == null ||
                    endLon == null || endLat == null || width == null) continue;

            if (!validCoordinates(startLon, startLat) ||
                    !validCoordinates(endLon, endLat)) continue;

            if (width <= 0 || width > 100) continue;
            if (startLon.equals(endLon) && startLat.equals(endLat)) continue;

            Map<String, Object> p = new HashMap<>();
            p.put("name", stringValue(road.get("name"), "Weg"));
            p.put("startLongitude", startLon);
            p.put("startLatitude", startLat);
            p.put("endLongitude", endLon);
            p.put("endLatitude", endLat);
            p.put("width", width);

            actions.add(createAction("place_road", p));
        }

        logBatch("Wegen", roads.size(), actions.size() - before);
    }

    // ==========================================
    // PARKEN
    // ==========================================

    private void addParkBatch(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Object value = args.get("parks");
        if (!validBatch(value)) return;

        List<?> parks = (List<?>) value;
        int before = actions.size();

        for (Object item : parks) {
            if (!(item instanceof Map)) continue;

            Map<?, ?> park = (Map<?, ?>) item;
            List<Map<String, Object>> coordinates =
                validateAreaCoordinates(park.get("coordinates"));

            if (coordinates == null) continue;

            Map<String, Object> p = new HashMap<>();
            p.put("name", stringValue(park.get("name"), "Park"));
            p.put("coordinates", coordinates);

            actions.add(createAction("place_park", p));
        }

        logBatch("Parken", parks.size(), actions.size() - before);
    }

    private void addParkingBatch(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Object value = args.get("parkingAreas");
        if (!validBatch(value)) return;

        List<?> areas = (List<?>) value;
        int before = actions.size();

        for (Object item : areas) {
            if (!(item instanceof Map)) continue;

            Map<?, ?> area = (Map<?, ?>) item;

            List<Map<String, Object>> coordinates =
                validateAreaCoordinates(area.get("coordinates"));

            Double spaces = number(area.get("parkingSpaces"));

            if (coordinates == null || spaces == null) continue;
            if (spaces < 0 || spaces > 100000 ||
                    spaces != Math.floor(spaces)) continue;

            Map<String, Object> p = new HashMap<>();
            p.put("name", stringValue(
                area.get("name"), "Parkeerterrein"
            ));
            p.put("coordinates", coordinates);
            p.put("parkingSpaces", spaces.intValue());

            actions.add(createAction("place_parking_area", p));
        }

        logBatch("Parkeerterreinen", areas.size(), actions.size() - before);
    }

    // ==========================================
    // GEBIEDSCONTROLE
    // ==========================================

    private List<Map<String, Object>> validateAreaCoordinates(
            Object value) {

        if (!(value instanceof List)) return null;

        List<?> input = (List<?>) value;

        if (input.size() < 3 || input.size() > 50) return null;

        List<Map<String, Object>> result = new ArrayList<>();

        for (Object item : input) {
            if (!(item instanceof Map)) return null;

            Map<?, ?> coordinate = (Map<?, ?>) item;

            Double lon = number(coordinate.get("longitude"));
            Double lat = number(coordinate.get("latitude"));

            if (lon == null || lat == null) return null;
            if (!validCoordinates(lon, lat)) return null;

            Map<String, Object> point = new HashMap<>();
            point.put("longitude", lon);
            point.put("latitude", lat);

            result.add(point);
        }

        return result;
    }

    // ==========================================
    // BESCHIKBARE LOCATIES
    // ==========================================

    private void addFindLocations(
            Map<?, ?> args,
            List<Map<String, Object>> actions) {

        Double countValue = number(args.get("count"));
        Double width = number(args.get("width"));
        Double depth = number(args.get("depth"));
        Double distance = number(args.get("minimumDistance"));

        if (countValue == null || width == null || depth == null) return;

        int count = countValue.intValue();

        if (count < 1 || count > MAX_BATCH_SIZE ||
                countValue != count) return;

        if (width <= 0 || width > 200 ||
                depth <= 0 || depth > 200) return;

        if (distance == null) distance = 5.0;
        if (distance < 0 || distance > 500) return;

        Map<String, Object> p = new HashMap<>();
        p.put("count", count);
        p.put("width", width);
        p.put("depth", depth);
        p.put("minimumDistance", distance);

        actions.add(createAction("find_available_locations", p));
    }

    // ==========================================
    // LOGGING
    // ==========================================

    private void logBatch(String name, int received, int added) {
        System.out.println(
            name + " batch: ontvangen=" + received +
            ", geldig=" + added +
            ", ongeldig=" + (received - added)
        );
    }
}
