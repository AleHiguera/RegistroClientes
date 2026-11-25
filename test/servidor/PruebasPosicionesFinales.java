package servidor;

import static servidor.Pruebas.caso;
import static servidor.Pruebas.iguales;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** El lugar final de cada jugador para el ELO, con empates y abandonos. */
final class PruebasPosicionesFinales {
    private PruebasPosicionesFinales() {}

    private static Map<String, Integer> de(Object... pares) {
        Map<String, Integer> mapa = new LinkedHashMap<>();
        for (int i = 0; i < pares.length; i += 2) {
            mapa.put((String) pares[i], (Integer) pares[i + 1]);
        }
        return mapa;
    }

    static void ejecutar() {
        caso("Lugares: el ganador primero y los demás por sus puntos", () ->
                iguales(de("a", 1, "b", 2, "c", 3),
                        PosicionesFinales.lugares(List.of("a", "b", "c"), List.of("a", "b", "c"), List.of("a"),
                                de("a", 20, "b", 10, "c", 5))));

        caso("Lugares: con los mismos puntos se comparte el lugar", () ->
                iguales(de("a", 1, "b", 2, "c", 2, "d", 3),
                        PosicionesFinales.lugares(List.of("a", "b", "c", "d"), List.of("a", "b", "c", "d"),
                                List.of("a"), de("a", 20, "b", 10, "c", 10, "d", 5))));

        caso("Lugares: los ganadores empatados comparten el 1.º", () ->
                iguales(de("a", 1, "b", 1, "c", 2),
                        PosicionesFinales.lugares(List.of("a", "b", "c"), List.of("a", "b", "c"),
                                List.of("a", "b"), de("a", 20, "b", 20, "c", 5))));

        caso("Lugares: quien abandona queda debajo aunque llevara más puntos", () ->
                iguales(de("a", 1, "b", 2, "c", 3),
                        PosicionesFinales.lugares(List.of("a", "b", "c"), List.of("a", "b"), List.of("a"),
                                de("a", 10, "b", 4, "c", 30))));

        caso("Lugares: si abandonan varios, se ordenan entre ellos por sus puntos", () ->
                iguales(de("a", 1, "b", 2, "c", 4, "d", 3),
                        PosicionesFinales.lugares(List.of("a", "b", "c", "d"), List.of("a", "b"), List.of("a"),
                                de("a", 10, "b", 4, "c", 2, "d", 20))));

        caso("Lugares: los que abandonan con los mismos puntos comparten lugar", () ->
                iguales(de("a", 1, "b", 2, "c", 2),
                        PosicionesFinales.lugares(List.of("a", "b", "c"), List.of("a"), List.of("a"),
                                de("a", 0, "b", 5, "c", 5))));

        caso("Lugares: ganar por abandono deja al que se quedó en el 1.º", () ->
                iguales(de("a", 2, "b", 1),
                        PosicionesFinales.lugares(List.of("a", "b"), List.of("b"), List.of("b"),
                                de("a", 30, "b", 0))));

        caso("Lugares: quien no tiene puntos cuenta con 0", () ->
                iguales(de("a", 1, "b", 2, "c", 2),
                        PosicionesFinales.lugares(List.of("a", "b", "c"), List.of("a", "b", "c"), List.of("a"),
                                de("a", 8))));

        caso("Lugares: sin ganadores, el que más puntos tiene es el 1.º", () ->
                iguales(de("a", 2, "b", 1),
                        PosicionesFinales.lugares(List.of("a", "b"), List.of("a", "b"), List.of(),
                                de("a", 3, "b", 9))));

        caso("Lugares: salen en el orden en que empezaron", () ->
                iguales(List.of("c", "a", "b"), List.copyOf(
                        PosicionesFinales.lugares(List.of("c", "a", "b"), List.of("c", "a", "b"), List.of("a"),
                                de("a", 9, "b", 5, "c", 1)).keySet())));

        caso("Lugares: alguien que no empezó la partida no aparece", () ->
                iguales(de("a", 1, "b", 2),
                        PosicionesFinales.lugares(List.of("a", "b"), List.of("a", "b", "z"), List.of("a"),
                                de("a", 9, "b", 5, "z", 50))));

        caso("Lugares: los empates no gastan el lugar siguiente", () ->
                iguales(de("a", 1, "b", 1, "c", 2, "d", 2, "e", 3),
                        PosicionesFinales.lugares(List.of("a", "b", "c", "d", "e"),
                                List.of("a", "b", "c", "d", "e"), List.of("a", "b"),
                                de("a", 20, "b", 20, "c", 8, "d", 8, "e", 1))));
    }
}
