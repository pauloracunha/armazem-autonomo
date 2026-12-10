package com.armazemautonomo.sim;

import java.util.Arrays;
import java.util.Optional;

public enum Direction {
    NORTH("north", 0, -1),
    SOUTH("south", 0, 1),
    EAST("east", 1, 0),
    WEST("west", -1, 0);

    private final String scriptName;
    private final int dx;
    private final int dy;

    Direction(String scriptName, int dx, int dy) {
        this.scriptName = scriptName;
        this.dx = dx;
        this.dy = dy;
    }

    public String scriptName() {
        return scriptName;
    }

    public int dx() {
        return dx;
    }

    public int dy() {
        return dy;
    }

    public static Optional<Direction> fromScript(Object value) {
        return Arrays.stream(values()).filter(d -> d.scriptName.equals(value)).findFirst();
    }
}
