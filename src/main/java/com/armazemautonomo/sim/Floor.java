package com.armazemautonomo.sim;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Planta do armazém. Coordenadas: x cresce para leste, y cresce para sul.
 *
 * @param id identificador estável da planta (usado, por exemplo, como semente visual no cliente)
 */
public record Floor(
        String id,
        int width,
        int height,
        Tile[][] tiles,
        Map<Position, String> shelves,
        List<Position> docks,
        List<Position> robotStarts) {

    public boolean inBounds(Position p) {
        return p.x() >= 0 && p.y() >= 0 && p.x() < width && p.y() < height;
    }

    public Tile tileAt(Position p) {
        return inBounds(p) ? tiles[p.y()][p.x()] : Tile.WALL;
    }

    public Optional<String> shelfItemAt(Position p) {
        return Optional.ofNullable(shelves.get(p));
    }

    /** Primeira estante com o item, varrendo linha a linha (determinístico). */
    public Optional<Position> findShelf(String item) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Position p = new Position(x, y);
                if (item.equals(shelves.get(p))) {
                    return Optional.of(p);
                }
            }
        }
        return Optional.empty();
    }

    /** Mapa em texto: {@code #} parede, {@code .} chão, {@code D} doca, {@code S} estante. */
    public List<String> rows() {
        return java.util.Arrays.stream(tiles).map(row -> {
            StringBuilder sb = new StringBuilder();
            for (Tile tile : row) {
                sb.append(switch (tile) {
                    case WALL -> '#';
                    case FLOOR -> '.';
                    case DOCK -> 'D';
                    case SHELF -> 'S';
                });
            }
            return sb.toString();
        }).toList();
    }
}
