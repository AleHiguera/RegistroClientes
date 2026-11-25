package servidor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * El lugar final de cada jugador para el ELO (1 es el mejor; los empatados comparten lugar).
 *
 * Primero van quienes se quedaron hasta el final: los ganadores en el 1.º lugar y luego el resto por sus puntos. Quien
 * abandonó queda debajo de todos los que se quedaron, aunque llevara más puntos, para que irse no salve a nadie de
 * perder; si abandonaron varios, se ordenan entre ellos por sus puntos. Con los mismos puntos se comparte el lugar.
 */
final class PosicionesFinales {
    private PosicionesFinales() {}

    /**
     * @param participantes quienes empezaron la partida
     * @param siguen        quienes seguían en la partida al terminar
     * @param ganadores     quienes ganaron, según el servidor
     * @param puntos        los puntos de cada uno; quien no aparece tiene 0
     */
    static Map<String, Integer> lugares(List<String> participantes, List<String> siguen, List<String> ganadores,
                                        Map<String, Integer> puntos) {
        List<String> seQuedaron = participantes.stream().filter(siguen::contains).toList();
        List<String> primeros = seQuedaron.stream().filter(ganadores::contains).toList();
        List<String> resto = seQuedaron.stream().filter(jugador -> !primeros.contains(jugador)).toList();
        List<String> abandonaron = participantes.stream().filter(jugador -> !siguen.contains(jugador)).toList();

        Map<String, Integer> lugares = new LinkedHashMap<>();
        primeros.forEach(jugador -> lugares.put(jugador, 1));
        int siguiente = primeros.isEmpty() ? 1 : 2;
        siguiente = ordenarPorPuntos(resto, puntos, siguiente, lugares);
        ordenarPorPuntos(abandonaron, puntos, siguiente, lugares);

        // En el orden en que empezaron, como el resto de la partida.
        Map<String, Integer> enOrden = new LinkedHashMap<>();
        participantes.forEach(jugador -> enOrden.put(jugador, lugares.get(jugador)));
        return enOrden;
    }

    /** Pone a [jugadores] desde el lugar [desde], de más a menos puntos; devuelve el lugar que sigue. */
    private static int ordenarPorPuntos(List<String> jugadores, Map<String, Integer> puntos, int desde,
                                        Map<String, Integer> lugares) {
        List<Integer> distintos = new ArrayList<>(new TreeSet<>(
                jugadores.stream().map(jugador -> puntos.getOrDefault(jugador, 0)).toList()).descendingSet());
        for (String jugador : jugadores) {
            lugares.put(jugador, desde + distintos.indexOf(puntos.getOrDefault(jugador, 0)));
        }
        return desde + distintos.size();
    }
}
