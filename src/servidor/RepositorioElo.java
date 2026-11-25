package servidor;

import java.util.List;

/** Dónde se guarda el ELO de cada jugador, para que se conserve entre partidas. */
interface RepositorioElo {
    /** El ELO actual del jugador; [Elo#INICIAL] si todavía no ha jugado o no se encuentra. */
    int eloDe(String usuario);

    /** Guarda el resultado de una partida: el nuevo ELO de cada jugador y la partida en su historial. */
    void guardar(String codigoSala, List<ResultadoElo> resultados);

    /** El que usa el servidor. Las pruebas y la consola lo dejan en memoria; el servidor web usa la base de datos. */
    final class Actual {
        static RepositorioElo repositorio = new EloEnMemoria();

        private Actual() {}
    }
}
