package servidor;

import static servidor.Pruebas.caso;
import static servidor.Pruebas.cierto;
import static servidor.Pruebas.iguales;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** El ranking del Salón de la Fama: orden, lugares, empates, el Top 10 y el puesto de quien consulta. */
final class PruebasSalonFama {
    private PruebasSalonFama() {}

    /** Mapa ordenado a partir de pares usuario, ELO. */
    private static Map<String, Integer> de(Object... paresUsuarioElo) {
        Map<String, Integer> elos = new LinkedHashMap<>();
        for (int i = 0; i < paresUsuarioElo.length; i += 2) {
            elos.put((String) paresUsuarioElo[i], (Integer) paresUsuarioElo[i + 1]);
        }
        return elos;
    }

    /** [cantidad] jugadores j1..jN, cada uno con 10 de ELO menos que el anterior (j1 el mejor). */
    private static Map<String, Integer> escalera(int cantidad) {
        Map<String, Integer> elos = new LinkedHashMap<>();
        for (int i = cantidad; i >= 1; i--) {
            elos.put("j" + i, 3000 - i * 10);
        }
        return elos;
    }

    private static List<String> usuarios(List<SalonFama.Puesto> puestos) {
        return puestos.stream().map(SalonFama.Puesto::usuario).toList();
    }

    private static List<Integer> lugares(List<SalonFama.Puesto> puestos) {
        return puestos.stream().map(SalonFama.Puesto::lugar).toList();
    }

    static void ejecutar() {
        // --- Orden ---
        caso("Salón: el Top es de 10", () -> iguales(10, SalonFama.TOP));

        caso("Salón: de mayor a menor ELO", () -> iguales(List.of("eva", "ana", "luis"),
                usuarios(SalonFama.ordenar(de("ana", 50, "luis", 10, "eva", 90)))));

        caso("Salón: cada uno con su lugar y su ELO", () -> iguales(
                List.of(new SalonFama.Puesto(1, "eva", 90), new SalonFama.Puesto(2, "ana", 50)),
                SalonFama.ordenar(de("ana", 50, "eva", 90))));

        caso("Salón: no importa en qué orden llegan", () -> iguales(
                SalonFama.ordenar(de("a", 3, "b", 2, "c", 1)), SalonFama.ordenar(de("c", 1, "a", 3, "b", 2))));

        caso("Salón: sin jugadores la lista está vacía", () -> iguales(List.of(), SalonFama.ordenar(Map.of())));

        // --- Empates ---
        caso("Salón: con el mismo ELO comparten lugar sin gastar el siguiente", () -> iguales(List.of(1, 2, 2, 3),
                lugares(SalonFama.ordenar(de("a", 90, "b", 50, "c", 50, "d", 10)))));

        caso("Salón: entre empatados se ordena por usuario, sin importar mayúsculas", () -> iguales(
                List.of("Ana", "beto", "Carla"), usuarios(SalonFama.ordenar(de("Carla", 0, "beto", 0, "Ana", 0)))));

        caso("Salón: todos en 0 quedan todos en 1.er lugar", () ->
                iguales(List.of(1, 1, 1), lugares(SalonFama.ordenar(de("a", 0, "b", 0, "c", 0)))));

        // --- Top 10 y mi puesto ---
        caso("Salón: con más de 10 solo se enseñan los 10 primeros", () -> {
            var ranking = SalonFama.para(escalera(25), "j1", 0);
            iguales(10, ranking.top().size());
            iguales(List.of("j1", "j2", "j3", "j4", "j5", "j6", "j7", "j8", "j9", "j10"), usuarios(ranking.top()));
            iguales(25, ranking.jugadores());
        });

        caso("Salón: si estoy en el Top 10 no me repito al final", () -> {
            var ranking = SalonFama.para(escalera(25), "j4", 0);
            iguales(null, ranking.yo());
            iguales(1L, ranking.top().stream().filter(p -> p.usuario().equals("j4")).count());
        });

        caso("Salón: siendo el 10.º sigo dentro del Top", () ->
                iguales(null, SalonFama.para(escalera(25), "j10", 0).yo()));

        caso("Salón: siendo el 11.º salgo aparte con mi lugar", () ->
                iguales(new SalonFama.Puesto(11, "j11", 2890), SalonFama.para(escalera(25), "j11", 0).yo()));

        caso("Salón: en el lugar 66 de 80, me veo en el 66 con mi ELO", () -> {
            var ranking = SalonFama.para(escalera(80), "j66", 0);
            iguales(new SalonFama.Puesto(66, "j66", 2340), ranking.yo());
            iguales(10, ranking.top().size());
        });

        caso("Salón: siendo el último también me veo", () ->
                iguales(80, SalonFama.para(escalera(80), "j80", 0).yo().lugar()));

        caso("Salón: con menos de 10 jugadores salen todos y yo entre ellos", () -> {
            var ranking = SalonFama.para(escalera(4), "j4", 0);
            iguales(4, ranking.top().size());
            iguales(null, ranking.yo());
        });

        caso("Salón: mi usuario se encuentra sin importar mayúsculas", () -> {
            iguales(null, SalonFama.para(escalera(25), "J3", 0).yo());
            iguales("j20", SalonFama.para(escalera(25), "J20", 0).yo().usuario());
        });

        caso("Salón: si no estoy en la lista, se me cuenta con mi ELO", () -> {
            var ranking = SalonFama.para(escalera(25), "nuevo", 0);
            iguales(new SalonFama.Puesto(26, "nuevo", 0), ranking.yo());
            iguales(26, ranking.jugadores());
        });

        caso("Salón: si no estoy en la lista pero mi ELO es alto, entro al Top", () -> {
            var ranking = SalonFama.para(escalera(25), "campeon", 5000);
            iguales("campeon", ranking.top().get(0).usuario());
            iguales(null, ranking.yo());
        });

        caso("Salón: empatado con el 10.º pero más abajo en la lista, salgo aparte con lugar 10", () -> {
            Map<String, Integer> elos = escalera(9);
            elos.put("k10", 100);
            elos.put("zeta", 100);
            var ranking = SalonFama.para(elos, "zeta", 0);
            iguales(List.of("j1", "j2", "j3", "j4", "j5", "j6", "j7", "j8", "j9", "k10"), usuarios(ranking.top()));
            iguales(new SalonFama.Puesto(10, "zeta", 100), ranking.yo());
        });

        caso("Salón: sin usuario solo se enseña el Top", () -> {
            var ranking = SalonFama.para(escalera(25), null, 0);
            iguales(null, ranking.yo());
            iguales(25, ranking.jugadores());
        });

        caso("Salón: con todo vacío, quien consulta sale solo en 1.er lugar", () -> {
            var ranking = SalonFama.para(Map.of(), "ana", 0);
            iguales(List.of(new SalonFama.Puesto(1, "ana", 0)), ranking.top());
            iguales(1, ranking.jugadores());
        });

        caso("Salón: no cambia el mapa que recibe", () -> {
            Map<String, Integer> elos = de("ana", 5);
            SalonFama.para(elos, "luis", 0);
            iguales(Map.of("ana", 5), elos);
        });

        // --- Se actualiza con el ELO ---
        caso("Salón: al ganar ELO se sube en el ranking", () -> {
            var elo = new EloEnMemoria();
            elo.poner("ana", 10);
            elo.poner("luis", 20);
            iguales(List.of("luis", "ana"), usuarios(SalonFama.para(elo.todos(), "ana", 0).top()));
            elo.guardar("P1", List.of(ResultadoElo.de("ana", 1, 10, 16), ResultadoElo.de("luis", 2, 20, -16)));
            iguales(List.of("ana", "luis"), usuarios(SalonFama.para(elo.todos(), "ana", 0).top()));
        });

        // --- JSON ---
        caso("Salón JSON: Top con lugar, usuario y ELO; yo null si estoy dentro", () -> iguales(
                "{\"ok\":true,\"mensaje\":\"Salón de la Fama.\",\"top\":[{\"lugar\":1,\"usuario\":\"eva\","
                        + "\"elo\":90},{\"lugar\":2,\"usuario\":\"ana\",\"elo\":50}],\"yo\":null,\"jugadores\":2}",
                Json.salonFama(SalonFama.para(de("ana", 50, "eva", 90), "ana", 0))));

        caso("Salón JSON: si estoy fuera, mi puesto va aparte", () -> cierto(
                Json.salonFama(SalonFama.para(escalera(80), "j66", 0))
                        .endsWith(",\"yo\":{\"lugar\":66,\"usuario\":\"j66\",\"elo\":2340},\"jugadores\":80}"),
                Json.salonFama(SalonFama.para(escalera(80), "j66", 0))));

        caso("Salón JSON: un usuario con comillas no rompe el JSON", () -> cierto(
                Json.salonFama(SalonFama.para(de("lu\"is", 1), null, 0)).contains("\"usuario\":\"lu\\\"is\""),
                "comillas sin escapar"));
    }
}
