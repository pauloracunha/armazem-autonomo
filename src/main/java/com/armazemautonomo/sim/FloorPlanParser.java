package com.armazemautonomo.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Converte uma planta em texto em {@link Floor}.
 *
 * <p>Legenda: {@code #} parede, {@code .} chão, {@code D} doca, {@code R} início de um robô (chão),
 * letra minúscula = estante cujo item vem de {@code legend}.
 */
public final class FloorPlanParser {

    private FloorPlanParser() {
    }

    public static Floor parse(String id, List<String> rows, Map<Character, String> legend) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("Planta vazia");
        }
        int width = rows.getFirst().length();
        int height = rows.size();
        Tile[][] tiles = new Tile[height][width];
        Map<Position, String> shelves = new HashMap<>();
        List<Position> docks = new ArrayList<>();
        List<Position> robots = new ArrayList<>();

        for (int y = 0; y < height; y++) {
            String row = rows.get(y);
            if (row.length() != width) {
                throw new IllegalArgumentException("Linha %d tem %d colunas, esperado %d".formatted(y, row.length(), width));
            }
            for (int x = 0; x < width; x++) {
                char c = row.charAt(x);
                Position p = new Position(x, y);
                tiles[y][x] = switch (c) {
                    case '#' -> Tile.WALL;
                    case '.' -> Tile.FLOOR;
                    case 'D' -> {
                        docks.add(p);
                        yield Tile.DOCK;
                    }
                    case 'R' -> {
                        robots.add(p);
                        yield Tile.FLOOR;
                    }
                    default -> {
                        String item = legend.get(c);
                        if (item == null) {
                            throw new IllegalArgumentException("Símbolo '%c' em (%d,%d) sem legenda".formatted(c, x, y));
                        }
                        shelves.put(p, item);
                        yield Tile.SHELF;
                    }
                };
            }
        }
        if (docks.isEmpty()) {
            throw new IllegalArgumentException("A planta precisa de pelo menos uma doca (D)");
        }
        if (robots.isEmpty()) {
            throw new IllegalArgumentException("A planta precisa de pelo menos um robô (R)");
        }
        return new Floor(id, width, height, tiles, Map.copyOf(shelves), List.copyOf(docks), List.copyOf(robots));
    }
}
