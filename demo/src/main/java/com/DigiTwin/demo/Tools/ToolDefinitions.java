
package com.DigiTwin.demo.Tools;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ToolDefinitions {

    // ==========================================
    // ALGEMENE TOOL DEFINITIE
    // ==========================================

    private static Map<String, Object> tool(
            String name,
            String description,
            Map<String, Object> parameters) {

        return Map.of(
            "type", "function",
            "function", Map.of(
                "name", name,
                "description", description,
                "parameters", parameters
            )
        );
    }

    private static Map<String, Object> emptyParameters() {
        return Map.of(
            "type", "object",
            "properties", Map.of(),
            "required", List.of()
        );
    }

    private static Map<String, Object> objectSchema(
            Map<String, Object> properties,
            List<String> required) {

        return Map.of(
            "type", "object",
            "properties", properties,
            "required", required
        );
    }

    private static Map<String, Object> numberSchema(String description) {
        return Map.of(
            "type", "number",
            "description", description
        );
    }

    private static Map<String, Object> stringSchema(String description) {
        return Map.of(
            "type", "string",
            "description", description
        );
    }

    private static Map<String, Object> stringSchema(
            String description,
            List<String> values) {

        return Map.of(
            "type", "string",
            "description", description,
            "enum", values
        );
    }

    private static Map<String, Object> coordinateSchema() {
        return objectSchema(
            Map.of(
                "longitude", numberSchema("Lengtegraad"),
                "latitude", numberSchema("Breedtegraad")
            ),
            List.of("longitude", "latitude")
        );
    }

    private static Map<String, Object> coordinatesArraySchema() {
        return Map.of(
            "type", "array",
            "description", "Hoekpunten van het gebied. Minimaal 3 coördinaten.",
            "minItems", 3,
            "items", coordinateSchema()
        );
    }

    private static Map<String, Object> batchTool(
            String name,
            String description,
            String propertyName,
            Map<String, Object> itemSchema) {

        Map<String, Object> parameters = new HashMap<>();

        parameters.put("type", "object");
        parameters.put(
            "properties",
            Map.of(
                propertyName,
                Map.of(
                    "type", "array",
                    "description", description,
                    "maxItems", 100,
                    "items", itemSchema
                )
            )
        );
        parameters.put("required", List.of(propertyName));

        return tool(name, description, parameters);
    }

    // ==========================================
    // GEBOUWSCATEGORIEËN
    // ==========================================

    private static List<String> buildingCategories() {
        return List.of(
            "VRIJSTAAND_HUIS",
            "RIJTJESWONING",
            "APPARTEMENT",
            "BEDRIJFSGEBOUW"
        );
    }

    private static Map<String, Object> buildingSchema() {
        return objectSchema(
            Map.of(
                "category", stringSchema(
                    "Type gebouw",
                    buildingCategories()
                ),
                "latitude", numberSchema("Breedtegraad"),
                "longitude", numberSchema("Lengtegraad"),
                "width", numberSchema("Breedte in meters"),
                "depth", numberSchema("Diepte in meters"),
                "height", numberSchema("Hoogte in meters"),
                "rotation", numberSchema("Rotatie in graden")
            ),
            List.of(
                "category",
                "latitude",
                "longitude",
                "width",
                "depth",
                "height"
            )
        );
    }

    // ==========================================
    // ÉÉN GEBOUW PLAATSEN
    // ==========================================

    private static Map<String, Object> placeBuildingTool() {
        return tool(
            "place_building",
            "Plaats één gebouw. Gebruik bij voorkeur place_buildings wanneer meerdere gebouwen nodig zijn.",
            buildingSchema()
        );
    }

    // ==========================================
    // MEERDERE GEBOUWEN PLAATSEN
    // ==========================================

    private static Map<String, Object> placeBuildingsTool() {
        return batchTool(
            "place_buildings",
            "Plaats meerdere gebouwen in één batch. Gebruik deze tool voor complete woonwijken en bedrijventerreinen. Geef alle gebouwen tegelijk mee. Gebruik de juiste categorie en realistische afmetingen.",
            "buildings",
            buildingSchema()
        );
    }

    // ==========================================
    // WEGEN
    // ==========================================

    private static Map<String, Object> roadSchema() {
        return objectSchema(
            Map.of(
                "name", stringSchema("Naam van de weg"),
                "startLongitude", numberSchema("Lengtegraad beginpunt"),
                "startLatitude", numberSchema("Breedtegraad beginpunt"),
                "endLongitude", numberSchema("Lengtegraad eindpunt"),
                "endLatitude", numberSchema("Breedtegraad eindpunt"),
                "width", numberSchema("Breedte van de weg in meters")
            ),
            List.of(
                "startLongitude",
                "startLatitude",
                "endLongitude",
                "endLatitude",
                "width"
            )
        );
    }

    private static Map<String, Object> placeRoadsTool() {
        return batchTool(
            "place_roads",
            "Plaats meerdere wegen in één batch. Maak een samenhangend wegennet dat woongebieden, appartementen, bedrijven en parkeerterreinen met elkaar verbindt. Geef per weg een beginpunt, eindpunt en breedte.",
            "roads",
            roadSchema()
        );
    }

    // ==========================================
    // PARKEN EN GROENGEBIEDEN
    // ==========================================

    private static Map<String, Object> parkSchema() {
        return objectSchema(
            Map.of(
                "name", stringSchema("Naam van het park"),
                "coordinates", coordinatesArraySchema()
            ),
            List.of("coordinates")
        );
    }

    private static Map<String, Object> placeParksTool() {
        return batchTool(
            "place_parks",
            "Plaats meerdere parken en groengebieden in één batch. Gebruik per park een polygon met minimaal drie hoekpunten. Verspreid het groen logisch over de wijk.",
            "parks",
            parkSchema()
        );
    }

    // ==========================================
    // PARKEERTERREINEN
    // ==========================================

    private static Map<String, Object> parkingAreaSchema() {
        return objectSchema(
            Map.of(
                "name", stringSchema("Naam van het parkeerterrein"),
                "coordinates", coordinatesArraySchema(),
                "parkingSpaces", Map.of(
                    "type", "integer",
                    "description", "Aantal parkeerplaatsen op het terrein."
                )
            ),
            List.of("coordinates", "parkingSpaces")
        );
    }

    private static Map<String, Object> placeParkingAreasTool() {
        return batchTool(
            "place_parking_areas",
            "Plaats meerdere parkeerterreinen in één batch. Gebruik polygonen met minimaal drie hoekpunten. Plaats parkeerterreinen logisch bij appartementen en bedrijven en geef de capaciteit op.",
            "parkingAreas",
            parkingAreaSchema()
        );
    }

    // ==========================================
    // ALLE BESCHIKBARE TOOLS
    // ==========================================

    public static List<Map<String, Object>> getTools() {

        return List.of(

            tool(
                "get_spoordok_context",
                "Haal de projectinformatie van Spoordok op, inclusief projectgrens, projectdoelen en bestaande scenario-objecten.",
                emptyParameters()
            ),

            tool(
                "calculate_scenario_metrics",
                "Bereken de actuele kengetallen van het scenario.",
                emptyParameters()
            ),

            tool(
                "validate_scenario",
                "Controleer of het huidige scenario voldoet aan de projectdoelen.",
                emptyParameters()
            ),

            tool(
                "find_available_locations",
                "Zoek geschikte locaties binnen de Spoordok-projectgrens.",
                objectSchema(
                    Map.of(
                        "count", Map.of(
                            "type", "integer",
                            "description", "Het gewenste aantal locaties."
                        ),
                        "width", numberSchema("Benodigde breedte in meters."),
                        "depth", numberSchema("Benodigde diepte in meters."),
                        "minimumDistance", numberSchema(
                            "Minimale afstand tussen locaties in meters."
                        )
                    ),
                    List.of("count", "width", "depth")
                )
            ),

            placeBuildingTool(),
            placeBuildingsTool(),
            placeRoadsTool(),
            placeParksTool(),
            placeParkingAreasTool(),

            tool(
                "zoom_to_location",
                "Verplaats de Cesium-camera naar de opgegeven locatie.",
                objectSchema(
                    Map.of(
                        "latitude", numberSchema("Breedtegraad"),
                        "longitude", numberSchema("Lengtegraad"),
                        "height", numberSchema("Camera hoogte in meters")
                    ),
                    List.of("latitude", "longitude", "height")
                )
            ),

            tool(
                "RetrieveEntities",
                "Haal de huidige entiteiten uit CesiumJS op.",
                emptyParameters()
            )
        );
    }

    // ==========================================
    // ALLEEN SCENARIOBOUW-TOOLS
    // ==========================================

    public static List<Map<String, Object>> getScenarioBuildingTools() {

        return List.of(
            placeBuildingTool(),
            placeBuildingsTool(),
            placeRoadsTool(),
            placeParksTool(),
            placeParkingAreasTool()
        );
    }
}
