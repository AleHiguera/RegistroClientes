package servidor;

import static servidor.Pruebas.caso;
import static servidor.Pruebas.cierto;
import static servidor.Pruebas.iguales;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** La fórmula del ELO multijugador, sin base de datos ni salas. */
final class PruebasElo {
    private PruebasElo() {}

    /** Arma un mapa ordenado a partir de pares jugador, valor. */
    private static Map<String, Integer> de(Object... paresJugadorValor) {
        Map<String, Integer> mapa = new LinkedHashMap<>();
        for (int i = 0; i < paresJugadorValor.length; i += 2) {
            mapa.put((String) paresJugadorValor[i], (Integer) paresJugadorValor[i + 1]);
        }
        return mapa;
    }

    /** N jugadores con el mismo ELO. */
    private static Map<String, Integer> todosCon(int cantidad, int elo) {
        Map<String, Integer> elos = new LinkedHashMap<>();
        for (int i = 1; i <= cantidad; i++) {
            elos.put("j" + i, elo);
        }
        return elos;
    }

    /** Cada jugador en un lugar distinto, en orden: j1 primero. */
    private static Map<String, Integer> enOrden(int cantidad) {
        Map<String, Integer> lugares = new LinkedHashMap<>();
        for (int i = 1; i <= cantidad; i++) {
            lugares.put("j" + i, i);
        }
        return lugares;
    }

    private static int suma(Map<String, Integer> cambios) {
        return cambios.values().stream().mapToInt(Integer::intValue).sum();
    }

    private static void lanza(Runnable accion, String explicacion) {
        try {
            accion.run();
        } catch (IllegalArgumentException esperado) {
            return;
        }
        throw new AssertionError(explicacion);
    }

    static void ejecutar() {
        // --- Configuración ---
        caso("ELO: se empieza con 0, nunca baja de 0 y K vale 32", () -> {
            iguales(0, Elo.INICIAL);
            iguales(0, Elo.MINIMO);
            iguales(32, Elo.K);
        });

        // --- Piso en 0 ---
        caso("ELO piso: si alcanza, el cambio queda igual", () -> iguales(-16, Elo.conPiso(100, -16)));

        caso("ELO piso: con justo lo que pierde, queda en 0", () -> iguales(-16, Elo.conPiso(16, -16)));

        caso("ELO piso: si perdería más de lo que tiene, solo pierde lo que tenía", () ->
                iguales(-5, Elo.conPiso(5, -16)));

        caso("ELO piso: con 0 no pierde nada", () -> iguales(0, Elo.conPiso(0, -16)));

        caso("ELO piso: lo que se gana nunca se recorta", () -> {
            iguales(16, Elo.conPiso(0, 16));
            iguales(0, Elo.conPiso(0, 0));
        });

        caso("ELO piso: dos jugadores nuevos: el ganador sube 16 y el perdedor se queda en 0", () ->
                iguales(de("ana", 16, "luis", 0), Elo.cambios(de("ana", 0, "luis", 0), de("ana", 1, "luis", 2))));

        caso("ELO piso: empatar entre nuevos no cambia nada", () ->
                iguales(de("ana", 0, "luis", 0), Elo.cambios(de("ana", 0, "luis", 0), de("ana", 1, "luis", 1))));

        caso("ELO piso: con 5 y perdiendo 16, pierde solo 5; el ganador recibe todo", () ->
                iguales(de("ana", 16, "luis", -5), Elo.cambios(de("ana", 5, "luis", 5), de("ana", 1, "luis", 2))));

        caso("ELO piso: tres nuevos: el primero sube, el segundo y el último se quedan en 0", () ->
                iguales(de("j1", 16, "j2", 0, "j3", 0), Elo.cambios(todosCon(3, 0), enOrden(3))));

        caso("ELO piso: seis nuevos en orden: solo los de la mitad de arriba suben", () -> {
            var cambios = Elo.cambios(todosCon(6, 0), enOrden(6));
            iguales(16, cambios.get("j1"));
            cierto(cambios.get("j2") > 0 && cambios.get("j3") > 0, cambios.toString());
            for (String perdedor : List.of("j4", "j5", "j6")) {
                iguales(0, cambios.get(perdedor));
            }
        });

        caso("ELO piso: partidas al azar desde 0: nadie queda nunca debajo de 0", () -> {
            Random azar = new Random(7);
            Map<String, Integer> elos = todosCon(4, 0);
            for (int partida = 0; partida < 500; partida++) {
                List<Integer> orden = new ArrayList<>(List.of(1, 2, 3, 4));
                Collections.shuffle(orden, azar);
                Map<String, Integer> lugares = new LinkedHashMap<>();
                for (int i = 0; i < 4; i++) {
                    lugares.put("j" + (i + 1), orden.get(i));
                }
                Elo.cambios(elos, lugares).forEach((jugador, cambio) -> elos.merge(jugador, cambio, Integer::sum));
                elos.values().forEach(valor -> cierto(valor >= 0, "quedó en " + valor));
            }
        });

        caso("ELO piso: con ELO alto la fórmula es la de siempre (no recorta)", () ->
                iguales(de("ana", 16, "luis", -16),
                        Elo.cambios(de("ana", 1000, "luis", 1000), de("ana", 1, "luis", 2))));

        // --- Esperado y resultado de un par ---
        caso("ELO: con el mismo ELO se espera la mitad", () -> iguales(0.5, Elo.esperado(1000, 1000)));

        caso("ELO: con 400 más se espera 10 a 1", () ->
                cierto(Math.abs(Elo.esperado(1400, 1000) - 10.0 / 11) < 1e-9, "" + Elo.esperado(1400, 1000)));

        caso("ELO: lo esperado de los dos lados suma 1", () -> {
            for (int diferencia : new int[] {0, 1, 37, 200, 399, 800, 1500}) {
                double suma = Elo.esperado(1000 + diferencia, 1000) + Elo.esperado(1000, 1000 + diferencia);
                cierto(Math.abs(suma - 1) < 1e-12, "diferencia " + diferencia + ": " + suma);
            }
        });

        caso("ELO: más ELO, más se espera de él", () ->
                cierto(Elo.esperado(1100, 1000) > Elo.esperado(1050, 1000), "no crece con el ELO"));

        caso("ELO: en un par gana 1 quien queda arriba, ½ si empatan y 0 quien queda abajo", () -> {
            iguales(1.0, Elo.resultado(1, 2));
            iguales(0.5, Elo.resultado(2, 2));
            iguales(0.0, Elo.resultado(3, 2));
        });

        // --- Redondeo ---
        caso("ELO: se redondea al entero más cercano", () -> {
            iguales(8, Elo.redondear(7.69));
            iguales(7, Elo.redondear(7.4));
            iguales(-8, Elo.redondear(-7.69));
            iguales(0, Elo.redondear(0.3));
            iguales(0, Elo.redondear(-0.3));
        });

        caso("ELO: las mitades se alejan del cero igual para los dos signos", () -> {
            iguales(3, Elo.redondear(2.5));
            iguales(-3, Elo.redondear(-2.5));
            iguales(1, Elo.redondear(0.5));
            iguales(-1, Elo.redondear(-0.5));
        });

        // --- Dos jugadores ---
        caso("ELO 2 jugadores: con el mismo ELO, quien gana sube 16 y quien pierde baja 16", () ->
                iguales(de("ana", 16, "luis", -16),
                        Elo.cambios(de("ana", 1000, "luis", 1000), de("ana", 1, "luis", 2))));

        caso("ELO 2 jugadores: un empate con el mismo ELO no mueve nada", () ->
                iguales(de("ana", 0, "luis", 0),
                        Elo.cambios(de("ana", 1000, "luis", 1000), de("ana", 1, "luis", 1))));

        caso("ELO 2 jugadores: si gana el favorito, gana poco", () ->
                iguales(de("fuerte", 8, "debil", -8),
                        Elo.cambios(de("fuerte", 1200, "debil", 1000), de("fuerte", 1, "debil", 2))));

        caso("ELO 2 jugadores: si gana el que no era favorito, gana mucho", () ->
                iguales(de("fuerte", -24, "debil", 24),
                        Elo.cambios(de("fuerte", 1200, "debil", 1000), de("fuerte", 2, "debil", 1))));

        caso("ELO 2 jugadores: empatar contra uno más fuerte da puntos al más débil", () ->
                iguales(de("fuerte", -8, "debil", 8),
                        Elo.cambios(de("fuerte", 1200, "debil", 1000), de("fuerte", 1, "debil", 1))));

        caso("ELO 2 jugadores: lo que uno gana el otro lo pierde, con cualquier ELO", () -> {
            Random azar = new Random(7);
            for (int i = 0; i < 500; i++) {
                int a = 600 + azar.nextInt(1200);
                int b = 600 + azar.nextInt(1200);
                int lugarB = 1 + azar.nextInt(2);
                var cambios = Elo.cambios(de("a", a, "b", b), de("a", 1, "b", lugarB));
                iguales(0, suma(cambios));
            }
        });

        // --- Varios jugadores ---
        caso("ELO 3 jugadores iguales: el 1.º sube 16, el 2.º queda igual y el 3.º baja 16", () ->
                iguales(de("j1", 16, "j2", 0, "j3", -16), Elo.cambios(todosCon(3, 1000), enOrden(3))));

        caso("ELO 4 jugadores iguales: 16, 5, −5 y −16", () ->
                iguales(de("j1", 16, "j2", 5, "j3", -5, "j4", -16), Elo.cambios(todosCon(4, 1000), enOrden(4))));

        caso("ELO 5 jugadores iguales: 16, 8, 0, −8 y −16", () ->
                iguales(de("j1", 16, "j2", 8, "j3", 0, "j4", -8, "j5", -16),
                        Elo.cambios(todosCon(5, 1000), enOrden(5))));

        caso("ELO 6 jugadores iguales: 16, 10, 3, −3, −10 y −16", () ->
                iguales(de("j1", 16, "j2", 10, "j3", 3, "j4", -3, "j5", -10, "j6", -16),
                        Elo.cambios(todosCon(6, 1000), enOrden(6))));

        caso("ELO: ganar a todos vale lo mismo con 2 que con 6 jugadores", () -> {
            for (int cantidad = 2; cantidad <= 6; cantidad++) {
                iguales(16, Elo.cambios(todosCon(cantidad, 1000), enOrden(cantidad)).get("j1"));
                iguales(-16, Elo.cambios(todosCon(cantidad, 1000), enOrden(cantidad)).get("j" + cantidad));
            }
        });

        // --- Empates ---
        caso("ELO: si todos empatan con el mismo ELO, nadie gana ni pierde", () -> {
            for (int cantidad = 2; cantidad <= 6; cantidad++) {
                Map<String, Integer> lugares = new LinkedHashMap<>();
                todosCon(cantidad, 1000).keySet().forEach(jugador -> lugares.put(jugador, 1));
                var cambios = Elo.cambios(todosCon(cantidad, 1000), lugares);
                cierto(cambios.values().stream().allMatch(cambio -> cambio == 0), cantidad + ": " + cambios);
            }
        });

        caso("ELO: dos empatados en el 1.º con el mismo ELO reciben lo mismo", () -> {
            var cambios = Elo.cambios(todosCon(3, 1000), de("j1", 1, "j2", 1, "j3", 2));
            iguales(de("j1", 8, "j2", 8, "j3", -16), cambios);
        });

        caso("ELO: empatados en el último lugar pierden lo mismo", () -> {
            var cambios = Elo.cambios(todosCon(4, 1000), de("j1", 1, "j2", 2, "j3", 3, "j4", 3));
            iguales(cambios.get("j3"), cambios.get("j4"));
            cierto(cambios.get("j3") < 0, "no perdieron: " + cambios);
        });

        caso("ELO: empatar con alguien es mejor que quedar debajo de él", () -> {
            var empate = Elo.cambios(todosCon(2, 1000), de("j1", 1, "j2", 1));
            var derrota = Elo.cambios(todosCon(2, 1000), de("j1", 1, "j2", 2));
            cierto(empate.get("j2") > derrota.get("j2"), empate + " " + derrota);
        });

        caso("ELO: el lugar compartido se trata igual sea cual sea su número", () -> {
            // Lo que importa es quién quedó arriba de quién, no el número del lugar.
            iguales(Elo.cambios(todosCon(3, 1000), de("j1", 1, "j2", 2, "j3", 2)),
                    Elo.cambios(todosCon(3, 1000), de("j1", 1, "j2", 5, "j3", 5)));
        });

        // --- Propiedades con cualquier ELO y lugar ---
        caso("ELO: nadie gana ni pierde más de K", () -> {
            Random azar = new Random(11);
            for (int i = 0; i < 1000; i++) {
                int cantidad = 2 + azar.nextInt(5);
                Map<String, Integer> elos = new LinkedHashMap<>();
                Map<String, Integer> lugares = new LinkedHashMap<>();
                for (int j = 1; j <= cantidad; j++) {
                    elos.put("j" + j, 200 + azar.nextInt(2600));
                    lugares.put("j" + j, 1 + azar.nextInt(cantidad));
                }
                for (int cambio : Elo.cambios(elos, lugares).values()) {
                    cierto(Math.abs(cambio) <= Elo.K, "cambio " + cambio + " con " + elos + " " + lugares);
                }
            }
        });

        caso("ELO: los puntos que se ganan y se pierden casi se compensan (solo el redondeo)", () -> {
            Random azar = new Random(13);
            for (int i = 0; i < 1000; i++) {
                int cantidad = 2 + azar.nextInt(5);
                Map<String, Integer> elos = new LinkedHashMap<>();
                Map<String, Integer> lugares = new LinkedHashMap<>();
                for (int j = 1; j <= cantidad; j++) {
                    elos.put("j" + j, 600 + azar.nextInt(1200));
                    lugares.put("j" + j, 1 + azar.nextInt(cantidad));
                }
                int suma = suma(Elo.cambios(elos, lugares));
                // Cada jugador redondea a lo más medio punto.
                cierto(Math.abs(suma) <= cantidad / 2, "suma " + suma + " con " + elos + " " + lugares);
            }
        });

        caso("ELO: el orden en que se listan los jugadores no cambia el resultado", () -> {
            Random azar = new Random(17);
            for (int i = 0; i < 200; i++) {
                int cantidad = 2 + azar.nextInt(5);
                List<String> nombres = new ArrayList<>();
                Map<String, Integer> elos = new LinkedHashMap<>();
                Map<String, Integer> lugares = new LinkedHashMap<>();
                for (int j = 1; j <= cantidad; j++) {
                    nombres.add("j" + j);
                    elos.put("j" + j, 700 + azar.nextInt(900));
                    lugares.put("j" + j, 1 + azar.nextInt(cantidad));
                }
                var original = Elo.cambios(elos, lugares);
                Collections.shuffle(nombres, azar);
                Map<String, Integer> elosRevueltos = new LinkedHashMap<>();
                Map<String, Integer> lugaresRevueltos = new LinkedHashMap<>();
                nombres.forEach(n -> {
                    elosRevueltos.put(n, elos.get(n));
                    lugaresRevueltos.put(n, lugares.get(n));
                });
                var revuelto = Elo.cambios(elosRevueltos, lugaresRevueltos);
                for (String n : nombres) {
                    iguales(original.get(n), revuelto.get(n));
                }
            }
        });

        caso("ELO: con el mismo ELO, quedar más arriba nunca da menos", () -> {
            for (int cantidad = 2; cantidad <= 6; cantidad++) {
                var cambios = Elo.cambios(todosCon(cantidad, 1000), enOrden(cantidad));
                for (int j = 1; j < cantidad; j++) {
                    cierto(cambios.get("j" + j) >= cambios.get("j" + (j + 1)), cantidad + ": " + cambios);
                }
            }
        });

        caso("ELO: ganar siempre suma y quedar último siempre resta", () -> {
            Random azar = new Random(19);
            for (int i = 0; i < 500; i++) {
                int cantidad = 2 + azar.nextInt(5);
                Map<String, Integer> elos = new LinkedHashMap<>();
                for (int j = 1; j <= cantidad; j++) {
                    elos.put("j" + j, 700 + azar.nextInt(900));
                }
                var cambios = Elo.cambios(elos, enOrden(cantidad));
                cierto(cambios.get("j1") >= 0, "el ganador perdió: " + elos + " " + cambios);
                cierto(cambios.get("j" + cantidad) <= 0, "el último ganó: " + elos + " " + cambios);
            }
        });

        caso("ELO: ganarle a alguien más fuerte da más que ganarle a uno más débil", () -> {
            int contraFuerte = Elo.cambios(de("yo", 1000, "rival", 1300), de("yo", 1, "rival", 2)).get("yo");
            int contraDebil = Elo.cambios(de("yo", 1000, "rival", 700), de("yo", 1, "rival", 2)).get("yo");
            cierto(contraFuerte > contraDebil, contraFuerte + " vs " + contraDebil);
        });

        caso("ELO: perder contra alguien mucho más fuerte casi no quita", () -> {
            int cambio = Elo.cambios(de("yo", 1000, "rival", 1800), de("yo", 2, "rival", 1)).get("yo");
            cierto(cambio >= -1 && cambio <= 0, "perdió " + cambio);
        });

        caso("ELO: el cálculo da lo mismo cada vez", () -> {
            var elos = de("a", 1043, "b", 987, "c", 1120, "d", 1001);
            var lugares = de("a", 2, "b", 1, "c", 3, "d", 3);
            iguales(Elo.cambios(elos, lugares), Elo.cambios(elos, lugares));
        });

        caso("ELO: los cambios salen en el mismo orden que los jugadores", () ->
                iguales(List.of("c", "a", "b"), List.copyOf(
                        Elo.cambios(de("c", 1000, "a", 1000, "b", 1000), de("c", 1, "a", 2, "b", 3)).keySet())));

        // --- Datos inválidos ---
        caso("ELO: con un solo jugador no se calcula", () ->
                lanza(() -> Elo.cambios(de("a", 1000), de("a", 1)), "calculó con uno"));

        caso("ELO: con más de 6 jugadores no se calcula", () ->
                lanza(() -> Elo.cambios(todosCon(7, 1000), enOrden(7)), "calculó con siete"));

        caso("ELO: cada jugador necesita su lugar", () ->
                lanza(() -> Elo.cambios(de("a", 1000, "b", 1000), de("a", 1, "c", 2)), "aceptó lugares de otros"));

        // --- Resultado ---
        caso("ELO: el resultado dice antes, cambio y después, y cuadra", () -> {
            var resultado = ResultadoElo.de("ana", 1, 1000, 16);
            iguales(1016, resultado.despues());
            iguales(1000, resultado.antes());
            iguales(16, resultado.cambio());
            iguales(1, resultado.lugar());
        });

        caso("ELO: un resultado que no cuadra no se acepta", () ->
                lanza(() -> new ResultadoElo("ana", 1, 1000, 16, 1020), "aceptó 1000 + 16 = 1020"));
    }
}
