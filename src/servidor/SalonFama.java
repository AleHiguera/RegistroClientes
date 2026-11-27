package servidor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * El Salón de la Fama: el ranking global de todos los jugadores registrados, de mayor a menor ELO.
 *
 * Se enseñan los [TOP] primeros. Si quien lo consulta no está entre ellos, también se le da su propio puesto para
 * que sepa dónde va sin buscarse; si sí está, no se repite.
 *
 * Con el mismo ELO se comparte el lugar sin gastar el siguiente (1, 2, 2, 3), igual que los lugares de la partida.
 * Entre empatados se ordena por nombre de usuario, sin distinguir mayúsculas, para que la lista siempre salga igual.
 */
final class SalonFama {
    static final int TOP = 10;

    /** Un puesto del ranking. */
    record Puesto(int lugar, String usuario, int elo) {}

    /** Lo que ve quien consulta: los primeros, su puesto si quedó fuera de ellos (si no, null) y cuántos son. */
    record Ranking(List<Puesto> top, Puesto yo, int jugadores) {}

    private static final Comparator<Map.Entry<String, Integer>> ORDEN =
            Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                    .thenComparing(jugador -> jugador.getKey().toLowerCase(Locale.ROOT))
                    .thenComparing(Map.Entry::getKey);

    private SalonFama() {}

    /** Todos los jugadores en orden, cada uno con su lugar. */
    static List<Puesto> ordenar(Map<String, Integer> elos) {
        List<Map.Entry<String, Integer>> enOrden = new ArrayList<>(elos.entrySet());
        enOrden.sort(ORDEN);
        List<Puesto> puestos = new ArrayList<>();
        int lugar = 0;
        Integer anterior = null;
        for (Map.Entry<String, Integer> jugador : enOrden) {
            if (!jugador.getValue().equals(anterior)) {
                lugar++;
                anterior = jugador.getValue();
            }
            puestos.add(new Puesto(lugar, jugador.getKey(), jugador.getValue()));
        }
        return puestos;
    }

    /**
     * El ranking que ve [usuario]. [elos] es el ELO de todos los registrados; si [usuario] no aparece (por ejemplo,
     * todavía no está guardado) se cuenta con [miElo].
     */
    static Ranking para(Map<String, Integer> elos, String usuario, int miElo) {
        Map<String, Integer> todos = new LinkedHashMap<>(elos);
        if (usuario != null && todos.keySet().stream().noneMatch(usuario::equalsIgnoreCase)) {
            todos.put(usuario, miElo);
        }
        List<Puesto> puestos = ordenar(todos);
        List<Puesto> top = List.copyOf(puestos.subList(0, Math.min(TOP, puestos.size())));
        Puesto yo = null;
        if (usuario != null && top.stream().noneMatch(puesto -> puesto.usuario().equalsIgnoreCase(usuario))) {
            yo = puestos.stream().filter(puesto -> puesto.usuario().equalsIgnoreCase(usuario)).findFirst()
                    .orElse(null);
        }
        return new Ranking(top, yo, puestos.size());
    }
}
