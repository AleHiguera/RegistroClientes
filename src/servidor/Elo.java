package servidor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Calcula cuánto ELO gana o pierde cada jugador al terminar una partida multijugador (de 2 a 6 jugadores).
 *
 * La partida se ve como un enfrentamiento de cada jugador contra cada uno de los demás. En cada par, quien quedó en
 * mejor lugar gana 1, quien quedó peor gana 0 y si empataron en el mismo lugar cada uno gana ½. A eso se le resta lo
 * que se esperaba según la diferencia de ELO, con la fórmula clásica: 1 / (1 + 10^((rival − propio) / 400)).
 *
 * La suma se multiplica por K / (N − 1): así ganar contra todos vale como mucho K, igual que en una partida de dos,
 * sin importar cuántos jugaran. Los pares son simétricos (lo que uno gana el otro lo pierde), por eso la suma de los
 * cambios es cero antes de redondear. Se redondea al entero más cercano, alejándose del cero en las mitades, para que
 * dos jugadores en la misma situación reciban exactamente lo mismo con signo contrario.
 *
 * Se empieza en 0 y el ELO nunca baja de [MINIMO]: si alguien perdería más de lo que tiene, se queda en 0 y solo
 * pierde lo que tenía. Los demás reciben su cambio completo.
 */
final class Elo {
    static final int INICIAL = 0;
    static final int MINIMO = 0;
    static final int K = 32;
    static final int MIN_JUGADORES = 2;
    static final int MAX_JUGADORES = 6;

    private Elo() {}

    /** Lo que se espera que saque [propio] contra [rival] en un par: entre 0 y 1. */
    static double esperado(int propio, int rival) {
        return 1.0 / (1.0 + Math.pow(10, (rival - propio) / 400.0));
    }

    /** Lo que sacó en un par según los lugares (1 es el mejor): 1 si quedó arriba, ½ si empató, 0 si abajo. */
    static double resultado(int lugarPropio, int lugarRival) {
        return lugarPropio < lugarRival ? 1.0 : lugarPropio == lugarRival ? 0.5 : 0.0;
    }

    /**
     * El cambio de ELO de cada jugador. [elos] es el ELO de cada uno antes de la partida y [lugares] el lugar en que
     * terminó (1 el mejor; los empatados comparten lugar). Devuelve los cambios en el orden de [elos].
     */
    static Map<String, Integer> cambios(Map<String, Integer> elos, Map<String, Integer> lugares) {
        if (!elos.keySet().equals(lugares.keySet())) {
            throw new IllegalArgumentException("Cada jugador necesita su ELO y su lugar.");
        }
        int cantidad = elos.size();
        if (cantidad < MIN_JUGADORES || cantidad > MAX_JUGADORES) {
            throw new IllegalArgumentException("El ELO se calcula con " + MIN_JUGADORES + " a " + MAX_JUGADORES
                    + " jugadores.");
        }
        List<String> jugadores = List.copyOf(elos.keySet());
        Map<String, Integer> cambios = new LinkedHashMap<>();
        for (String jugador : jugadores) {
            double suma = 0;
            for (String rival : jugadores) {
                if (!rival.equals(jugador)) {
                    suma += resultado(lugares.get(jugador), lugares.get(rival))
                            - esperado(elos.get(jugador), elos.get(rival));
                }
            }
            cambios.put(jugador, conPiso(elos.get(jugador), redondear(K * suma / (cantidad - 1))));
        }
        return cambios;
    }

    /** El cambio recortado para que [antes] + cambio no baje de [MINIMO]. */
    static int conPiso(int antes, int cambio) {
        return Math.max(cambio, MINIMO - antes);
    }

    /** Al entero más cercano; las mitades se alejan del cero, igual para positivos y negativos. */
    static int redondear(double valor) {
        long entero = Math.round(Math.abs(valor));
        return (int) (valor < 0 ? -entero : entero);
    }
}
