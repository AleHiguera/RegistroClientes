package servidor;

import java.util.List;
import java.util.Map;

/** Dónde se guarda el ELO de cada jugador, para que se conserve entre partidas. */
interface RepositorioElo {
    /** El ELO actual del jugador; [Elo#INICIAL] si todavía no ha jugado o no se encuentra. */
    int eloDe(String usuario);

    /** Guarda el resultado de una partida: el nuevo ELO de cada jugador y la partida en su historial. */
    void guardar(String codigoSala, List<ResultadoElo> resultados);

    /** El ELO actual de todos los jugadores registrados, para el Salón de la Fama. Vacío si no se puede leer. */
    Map<String, Integer> todos();

    /** El que usa el servidor. Las pruebas y la consola lo dejan en memoria; el servidor web usa la base de datos. */
    final class Actual {
        static RepositorioElo repositorio = new EloEnMemoria();

        private Actual() {}
    }
}
