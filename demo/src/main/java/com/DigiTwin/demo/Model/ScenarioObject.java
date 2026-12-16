
package com.DigiTwin.demo.Model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ScenarioObject {

    private String id;
    private String type;
    private String name;

    private Position position;
    private Dimensions dimensions;
    private Geometry geometry;

    private double rotation;

    private ModelReference model;

    private Map<String, Object> properties = new HashMap<>();

    public ScenarioObject() {}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Position getPosition() {
        return position;
    }

    public void setPosition(Position position) {
        this.position = position;
    }

    public Dimensions getDimensions() {
        return dimensions;
    }

    public void setDimensions(Dimensions dimensions) {
        this.dimensions = dimensions;
    }

    public Geometry getGeometry() {
        return geometry;
    }

    public void setGeometry(Geometry geometry) {
        this.geometry = geometry;
    }

    public double getRotation() {
        return rotation;
    }

    public void setRotation(double rotation) {
        this.rotation = rotation;
    }

    public ModelReference getModel() {
        return model;
    }

    public void setModel(ModelReference model) {
        this.model = model;
    }

    public Map<String, Object> getProperties() {
        return properties;
    }

    public void setProperties(Map<String, Object> properties) {
        this.properties = properties;
    }


    // ======================================
    // POSITIE
    // ======================================

    public static class Position {

        private double latitude;
        private double longitude;
        private double height;

        public Position() {}

        public double getLatitude() {
            return latitude;
        }

        public void setLatitude(double latitude) {
            this.latitude = latitude;
        }

        public double getLongitude() {
            return longitude;
        }

        public void setLongitude(double longitude) {
            this.longitude = longitude;
        }

        public double getHeight() {
            return height;
        }

        public void setHeight(double height) {
            this.height = height;
        }
    }


    // ======================================
    // AFMETINGEN GEBOUWEN
    // ======================================

    public static class Dimensions {

        private double width;
        private double depth;
        private double height;

        public Dimensions() {}

        public double getWidth() {
            return width;
        }

        public void setWidth(double width) {
            this.width = width;
        }

        public double getDepth() {
            return depth;
        }

        public void setDepth(double depth) {
            this.depth = depth;
        }

        public double getHeight() {
            return height;
        }

        public void setHeight(double height) {
            this.height = height;
        }
    }


    // ======================================
    // GEOMETRIE
    // ======================================

    public static class Geometry {

        // Voor wegen
        private Position start;
        private Position end;

        // Voor polygonen: parken, parkeerterreinen en bouwzones
        private List<Coordinate> coordinates = new ArrayList<>();

        public Geometry() {}

        public Position getStart() {
            return start;
        }

        public void setStart(Position start) {
            this.start = start;
        }

        public Position getEnd() {
            return end;
        }

        public void setEnd(Position end) {
            this.end = end;
        }

        public List<Coordinate> getCoordinates() {
            return coordinates;
        }

        public void setCoordinates(List<Coordinate> coordinates) {
            this.coordinates = coordinates;
        }
    }


    // ======================================
    // POLYGOON COORDINATEN
    // ======================================

    public static class Coordinate {

        private double longitude;
        private double latitude;

        public Coordinate() {}

        public double getLongitude() {
            return longitude;
        }

        public void setLongitude(double longitude) {
            this.longitude = longitude;
        }

        public double getLatitude() {
            return latitude;
        }

        public void setLatitude(double latitude) {
            this.latitude = latitude;
        }
    }


    // ======================================
    // 3D MODELREFERENTIE
    // ======================================

    public static class ModelReference {

        private String type;
        private String assetId;

        public ModelReference() {}

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getAssetId() {
            return assetId;
        }

        public void setAssetId(String assetId) {
            this.assetId = assetId;
        }
    }
}
