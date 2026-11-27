package servidor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Guarda el ELO mientras el programa sigue abierto. Sirve para las pruebas, que no deben tocar la base de datos. */
final class EloEnMemoria implements RepositorioElo {
    private final Map<String, Integer> elos = new HashMap<>();
    /** Cómo se escribió cada usuario, para enseñarlo tal cual en el Salón de la Fama. */
    private final Map<String, String> nombres = new LinkedHashMap<>();
    private final List<ResultadoElo> historial = new ArrayList<>();
    private final List<String> salas = new ArrayList<>();
    private final int inicial;

    EloEnMemoria() {
        this(Elo.INICIAL);
    }

    /** Para las pruebas: todos los que todavía no tienen ELO guardado empiezan con [inicial]. */
    EloEnMemoria(int inicial) {
        this.inicial = inicial;
    }

    @Override
    public synchronized int eloDe(String usuario) {
        return elos.getOrDefault(clave(usuario), inicial);
    }

    @Override
    public synchronized void guardar(String codigoSala, List<ResultadoElo> resultados) {
        for (ResultadoElo resultado : resultados) {
            elos.put(clave(resultado.usuario()), resultado.despues());
            nombres.putIfAbsent(clave(resultado.usuario()), resultado.usuario());
            historial.add(resultado);
        }
        salas.add(codigoSala);
    }

    /** Para las pruebas: pone el ELO de un jugador como si ya hubiera jugado. */
    synchronized void poner(String usuario, int elo) {
        elos.put(clave(usuario), elo);
        nombres.putIfAbsent(clave(usuario), usuario);
    }

    @Override
    public synchronized Map<String, Integer> todos() {
        Map<String, Integer> todos = new LinkedHashMap<>();
        nombres.forEach((clave, usuario) -> todos.put(usuario, elos.get(clave)));
        return todos;
    }

    synchronized List<ResultadoElo> historial() {
        return List.copyOf(historial);
    }

    /** Las salas guardadas, una vez por partida terminada. */
    synchronized List<String> salasGuardadas() {
        return List.copyOf(salas);
    }

    /** Los usuarios no distinguen mayúsculas, igual que en la base de datos. */
    private static String clave(String usuario) {
        return usuario.toLowerCase(Locale.ROOT);
    }
}
