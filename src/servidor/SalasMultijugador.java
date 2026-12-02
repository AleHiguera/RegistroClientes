package servidor;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Salas de espera del modo multijugador. Viven en memoria: se pierden si el servidor se reinicia.
 * El anfitrión crea la sala y comparte su código; si sale antes de comenzar, la sala se cierra para todos.
 * Ya comenzada, el anfitrión es un jugador más: la partida sigue hasta que no quede nadie.
 * Cada jugador se marca como listo; cuando lo están todos (y son al menos dos) la partida comienza sola.
 * Desde entonces ya no entra nadie nuevo: solo vuelven quienes ya estaban dentro.
 * Al comenzar, cada jugador coloca los números iniciales de su propio tablero y lo finaliza; los dados no
 * se lanzan hasta que todos lo hayan hecho. Los tableros se guardan por usuario: nadie toca el de otro.
 * Los dados los lanza solo el servidor, un único resultado por ronda para toda la partida. La siguiente
 * ronda se lanza cuando todos jugaron la actual; quien llenó su tablero ya no hace esperar a nadie.
 * También se registra en qué ronda completa cada jugador cada zona; los puntos los calcula la app, que
 * conoce los mapas. El registro no se borra cuando alguien sale: su lugar queda ocupado y nadie sube.
 * Al terminar cada ronda se revisa si alguien llegó a la meta (según cuántos empezaron) o si ya nadie puede
 * jugar; entonces la partida termina y gana quien tenga más puntos, o todos los empatados.
 * Quien deja de consultar sale: en la partida en juego al minuto, cuenta como abandono; en la sala de espera, al
 * perder su sesión. Si en la partida solo queda uno, gana por abandono de los demás.
 */
public final class SalasMultijugador {
    public static final int MIN_JUGADORES = 2;
    public static final int MAX_JUGADORES = 6;
    public static final int CANTIDAD_MAPAS = 4;

    // Holgado a propósito: en el celular la app se detiene mientras el anfitrión comparte el código en otra app.
    static final long SIN_CONTACTO_MAX_MS = 5 * 60 * 1000L;
    // Con la partida en juego la app consulta cada 2 s: quien deja de hacerlo tanto tiempo perdió la conexión,
    // y eso cuenta como abandono para no dejar a los demás esperando su turno. Un minuto deja salir un momento
    // de la app en el celular (contestar un mensaje) sin perder la partida.
    static final long SIN_CONTACTO_EN_PARTIDA_MS = 60 * 1000L;

    // Las pruebas lo adelantan para simular que pasó el tiempo.
    static LongSupplier reloj = System::currentTimeMillis;

    /**
     * Si el usuario todavía tiene una sesión viva. Quien perdió la conexión deja de enviar latidos, y entonces ya
     * no ocupa su lugar en la sala de espera. El servidor web lo conecta con sus sesiones.
     */
    static Predicate<String> conectado = usuario -> true;

    public static final String MENSAJE_INACTIVIDAD = "Te sacaron por inactividad.";
    private static final String MENSAJE_NO_DISPONIBLE = "Esta partida ya no está disponible.";

    // usuario → código de la sala de la que lo sacaron por no consultar, para decírselo cuando vuelva.
    private static final Map<String, String> SACADOS_POR_INACTIVIDAD = new HashMap<>();

    // Todos los métodos son synchronized: una sala llena no debe aceptar a dos jugadores a la vez.
    private static final Map<String, Sala> SALAS = new HashMap<>();

    private static final List<Integer> NUMEROS_INICIALES = List.of(1, 2, 3, 4, 5, 6);
    private static final SecureRandom DADO = new SecureRandom();

    /**
     * Lo que ve un jugador de la sala. [listos] y [finalizados] van en el mismo orden que [jugadores].
     * [miTablero] son los números iniciales de quien consulta (vacío si no ha finalizado): los ajenos no se envían.
     * [ronda] vale 0 hasta el primer lanzamiento, y entonces [dados] está vacío. [jugaron] son quienes ya no
     * deben nada en esta ronda, incluidos los que llenaron su tablero. [zonas] dice, por número de zona, en
     * qué ronda la completó cada jugador. [tablerosFinales] es el último tablero de cada uno de los que empezaron
     * (también de quien abandonó), en el orden en que entraron; solo se envía con la partida terminada, para que
     * nadie vea el tablero de otro mientras se juega. [elos] es el ELO de cada jugador (el de antes de la partida,
     * también de quien abandonó) y [resultadosElo], con la partida terminada, cómo le cambió a cada uno.
     * [tablerosEnJuego] es, mientras se juega, cómo quedó el tablero de cada uno de los demás al terminar la ronda
     * anterior (el propio no va: la app ya lo tiene). Se actualiza al cerrar cada ronda y no al mover, para que
     * nadie copie el movimiento de otro en la ronda en curso: todos juegan con los mismos dados.
     */
    public record Vista(String codigo, int mapa, int capacidad, String anfitrion, List<String> jugadores,
                        List<String> listos, boolean comenzada, List<String> finalizados, boolean configurada,
                        List<Integer> miTablero, int ronda, List<Integer> dados, List<String> jugaron,
                        Map<Integer, Map<String, Integer>> zonas, int meta, boolean terminada,
                        List<String> ganadores, boolean porAbandono, Map<String, String> tablerosFinales,
                        Map<String, Integer> elos, Map<String, ResultadoElo> resultadosElo,
                        Map<String, String> tablerosEnJuego) {
        /** Sin los tableros de los demás durante la partida. */
        public Vista(String codigo, int mapa, int capacidad, String anfitrion, List<String> jugadores,
                     List<String> listos, boolean comenzada, List<String> finalizados, boolean configurada,
                     List<Integer> miTablero, int ronda, List<Integer> dados, List<String> jugaron,
                     Map<Integer, Map<String, Integer>> zonas, int meta, boolean terminada,
                     List<String> ganadores, boolean porAbandono, Map<String, String> tablerosFinales,
                     Map<String, Integer> elos, Map<String, ResultadoElo> resultadosElo) {
            this(codigo, mapa, capacidad, anfitrion, jugadores, listos, comenzada, finalizados, configurada,
                    miTablero, ronda, dados, jugaron, zonas, meta, terminada, ganadores, porAbandono,
                    tablerosFinales, elos, resultadosElo, Map.of());
        }

        /** Sin tableros finales ni ELO: así se arma en las pruebas que no los usan. */
        public Vista(String codigo, int mapa, int capacidad, String anfitrion, List<String> jugadores,
                     List<String> listos, boolean comenzada, List<String> finalizados, boolean configurada,
                     List<Integer> miTablero, int ronda, List<Integer> dados, List<String> jugaron,
                     Map<Integer, Map<String, Integer>> zonas, int meta, boolean terminada,
                     List<String> ganadores, boolean porAbandono) {
            this(codigo, mapa, capacidad, anfitrion, jugadores, listos, comenzada, finalizados, configurada,
                    miTablero, ronda, dados, jugaron, zonas, meta, terminada, ganadores, porAbandono, Map.of());
        }

        /** Sin ELO. */
        public Vista(String codigo, int mapa, int capacidad, String anfitrion, List<String> jugadores,
                     List<String> listos, boolean comenzada, List<String> finalizados, boolean configurada,
                     List<Integer> miTablero, int ronda, List<Integer> dados, List<String> jugaron,
                     Map<Integer, Map<String, Integer>> zonas, int meta, boolean terminada,
                     List<String> ganadores, boolean porAbandono, Map<String, String> tablerosFinales) {
            this(codigo, mapa, capacidad, anfitrion, jugadores, listos, comenzada, finalizados, configurada,
                    miTablero, ronda, dados, jugaron, zonas, meta, terminada, ganadores, porAbandono,
                    tablerosFinales, Map.of(), Map.of());
        }
    }

    public record Resultado(boolean exito, String mensaje, Vista sala) {
        static Resultado ok(String mensaje, Vista sala) {
            return new Resultado(true, mensaje, sala);
        }

        static Resultado error(String mensaje) {
            return new Resultado(false, mensaje, null);
        }
    }

    private static final class Sala {
        private final String codigo;
        private final int mapa;
        private final int capacidad;
        private final String anfitrion;
        // usuario → momento de su última consulta, en orden de llegada
        private final Map<String, Long> jugadores = new LinkedHashMap<>();
        private final Set<String> listos = new HashSet<>();
        private boolean comenzada;
        // usuario → sus números iniciales, en el orden de las celdas iniciales del mapa
        private final Map<String, List<Integer>> tableros = new HashMap<>();
        private int ronda;
        private List<Integer> dados = List.of();
        private final Set<String> jugaron = new HashSet<>();
        private final Set<String> tablerosLlenos = new HashSet<>();
        // número de zona → usuario → ronda en que la completó
        private final Map<Integer, Map<String, Integer>> zonas = new TreeMap<>();
        // La meta se fija con los que empezaron y no cambia aunque alguien salga.
        private int jugadoresAlComenzar;
        private boolean terminada;
        private List<String> ganadores = List.of();
        // Terminó porque todos los demás salieron: gana quien se quedó, tenga los puntos que tenga.
        private boolean porAbandono;
        // Quienes empezaron la partida, en orden de llegada; no cambia aunque alguien salga.
        private List<String> participantes = List.of();
        // usuario → su último tablero (ver [TableroEnviado]); se conserva aunque abandone.
        private final Map<String, String> ultimosTableros = new HashMap<>();
        // Cómo iba el tablero de cada uno al cerrar la ronda anterior: lo que los demás ven mientras se juega.
        private Map<String, String> tablerosDeLaRonda = Map.of();
        // usuario → su ELO al entrar a la sala, que es el de antes de la partida; se conserva aunque salga.
        private final Map<String, Integer> elos = new LinkedHashMap<>();
        // Con la partida terminada: cómo le cambió el ELO a cada uno de los que empezaron.
        private Map<String, ResultadoElo> resultadosElo = Map.of();

        Sala(String codigo, int mapa, int capacidad, String anfitrion) {
            this.codigo = codigo;
            this.mapa = mapa;
            this.capacidad = capacidad;
            this.anfitrion = anfitrion;
            jugadores.put(anfitrion, reloj.getAsLong());
            recordarElo(anfitrion);
        }

        /** Lee el ELO del jugador al entrar; mientras está en la sala no puede cambiar, porque no juega otra. */
        void recordarElo(String usuario) {
            elos.computeIfAbsent(usuario, RepositorioElo.Actual.repositorio::eloDe);
        }

        /** El ELO de quienes están en la sala y de quienes empezaron la partida, aunque hayan salido. */
        private Map<String, Integer> elosVisibles() {
            Map<String, Integer> visibles = new LinkedHashMap<>();
            for (String jugador : participantes) {
                visibles.put(jugador, elos.getOrDefault(jugador, Elo.INICIAL));
            }
            for (String jugador : jugadores.keySet()) {
                visibles.putIfAbsent(jugador, elos.getOrDefault(jugador, Elo.INICIAL));
            }
            return visibles;
        }

        /**
         * Al terminar la partida, una sola vez: calcula el ELO de todos los que empezaron con el que tenían antes y
         * su lugar final, y lo guarda. Si no se puede guardar, igual se muestra; el error queda en el registro.
         */
        void aplicarElo() {
            if (!resultadosElo.isEmpty() || participantes.size() < Elo.MIN_JUGADORES) {
                return;
            }
            Map<String, Integer> antes = new LinkedHashMap<>();
            participantes.forEach(jugador -> antes.put(jugador, elos.getOrDefault(jugador, Elo.INICIAL)));
            Map<String, Integer> lugares = PosicionesFinales.lugares(participantes,
                    List.copyOf(jugadores.keySet()), ganadores, Puntuacion.puntos(mapa, zonas));
            Map<String, Integer> cambios = Elo.cambios(antes, lugares);

            Map<String, ResultadoElo> resultados = new LinkedHashMap<>();
            for (String jugador : participantes) {
                resultados.put(jugador,
                        ResultadoElo.de(jugador, lugares.get(jugador), antes.get(jugador), cambios.get(jugador)));
            }
            resultadosElo = resultados;
            try {
                RepositorioElo.Actual.repositorio.guardar(codigo, List.copyOf(resultados.values()));
            } catch (RuntimeException e) {
                System.err.println("[!] No se pudo guardar el ELO de la sala " + codigo + ": " + e.getMessage());
            }
        }

        Vista vista(String usuario) {
            List<String> enOrden = List.copyOf(jugadores.keySet());
            return new Vista(codigo, mapa, capacidad, anfitrion, enOrden,
                    enOrden.stream().filter(listos::contains).toList(), comenzada,
                    enOrden.stream().filter(tableros::containsKey).toList(),
                    // Se calcula: quien falta y se va deja de frenar a los demás.
                    tablerosConfigurados(),
                    tableros.getOrDefault(usuario, List.of()), ronda, dados,
                    enOrden.stream().filter(this::yaNoDebeNada).toList(), copiaDeZonas(),
                    comenzada ? meta() : 0, terminada, ganadores, porAbandono, tablerosFinales(),
                    elosVisibles(), resultadosElo, tablerosEnJuego(usuario));
        }

        /** Mientras se juega, los tableros de los demás tal como quedaron al cerrar la ronda anterior. */
        private Map<String, String> tablerosEnJuego(String usuario) {
            Map<String, String> ajenos = new LinkedHashMap<>();
            if (comenzada && !terminada) {
                tablerosDeLaRonda.forEach((jugador, tablero) -> {
                    if (!jugador.equals(usuario)) {
                        ajenos.put(jugador, tablero);
                    }
                });
            }
            return ajenos;
        }

        /** Toma la foto de los tableros de quienes empezaron, en su orden, al cerrar una ronda. */
        private void fotografiarTableros() {
            Map<String, String> foto = new LinkedHashMap<>();
            for (String participante : participantes) {
                String tablero = ultimosTableros.get(participante);
                if (tablero != null) {
                    foto.put(participante, tablero);
                }
            }
            tablerosDeLaRonda = foto;
        }

        private Map<String, String> tablerosFinales() {
            Map<String, String> finales = new LinkedHashMap<>();
            if (terminada) {
                for (String participante : participantes) {
                    String tablero = ultimosTableros.get(participante);
                    if (tablero != null) {
                        finales.put(participante, tablero);
                    }
                }
            }
            return finales;
        }

        /** Guarda el tablero que mandó el jugador, si es válido; uno mal formado se ignora sin frenar el juego. */
        void recordarTablero(String usuario, String tablero) {
            if (TableroEnviado.esValido(tablero)) {
                ultimosTableros.put(usuario, tablero);
            }
        }

        private Map<Integer, Map<String, Integer>> copiaDeZonas() {
            Map<Integer, Map<String, Integer>> copia = new TreeMap<>();
            zonas.forEach((zona, rondas) -> copia.put(zona, new LinkedHashMap<>(rondas)));
            return copia;
        }

        boolean tablerosConfigurados() {
            return comenzada && tableros.keySet().containsAll(jugadores.keySet());
        }

        boolean yaNoDebeNada(String jugador) {
            return jugaron.contains(jugador) || tablerosLlenos.contains(jugador);
        }

        int meta() {
            return Puntuacion.metaPara(jugadoresAlComenzar);
        }

        /**
         * Cuando no se espera a nadie: si alguien llegó a la meta o ya nadie puede jugar, la partida termina; si no,
         * se lanza la siguiente ronda. Se revisa al final de la ronda, nunca a mitad: como todos juegan con los
         * mismos dados, terminarla antes premiaría a quien confirma más rápido.
         */
        void avanzarRonda() {
            boolean rondaTerminada = ronda == 0 || jugadores.keySet().stream().allMatch(this::yaNoDebeNada);
            if (terminada || !tablerosConfigurados() || !rondaTerminada) {
                return;
            }
            if (ronda > 0) {
                Map<String, Integer> puntos = Puntuacion.puntos(mapa, zonas);
                boolean alguienLlego = puntos.values().stream().anyMatch(total -> total >= meta());
                boolean nadiePuedeJugar = tablerosLlenos.containsAll(jugadores.keySet());
                if (alguienLlego || nadiePuedeJugar) {
                    terminada = true;
                    ganadores = Puntuacion.ganadores(puntos, jugadores.keySet());
                    aplicarElo();
                    return;
                }
            }
            // La ronda anterior quedó cerrada: ya se puede enseñar cómo quedó cada tablero.
            fotografiarTableros();
            ronda++;
            dados = List.of(DADO.nextInt(6) + 1, DADO.nextInt(6) + 1);
            jugaron.clear();
        }

        /** Si de los que empezaron solo queda uno, gana por abandono de los demás. */
        void terminarSiQuedaUno() {
            if (comenzada && !terminada && jugadores.size() == 1) {
                terminada = true;
                porAbandono = true;
                ganadores = List.copyOf(jugadores.keySet());
                aplicarElo();
            }
        }

        /** La partida empieza en cuanto no falta nadie por confirmar. */
        void comenzarSiTodosListos() {
            if (!comenzada && jugadores.size() >= MIN_JUGADORES && listos.containsAll(jugadores.keySet())) {
                comenzada = true;
                jugadoresAlComenzar = jugadores.size();
                participantes = List.copyOf(jugadores.keySet());
            }
        }
    }

    private SalasMultijugador() {}

    public static synchronized Resultado crear(String usuario, int mapa, int capacidad) {
        if (mapa < 1 || mapa > CANTIDAD_MAPAS) {
            return Resultado.error("Ese mapa no existe.");
        }
        if (capacidad < MIN_JUGADORES || capacidad > MAX_JUGADORES) {
            return Resultado.error("La sala debe ser de " + MIN_JUGADORES + " a " + MAX_JUGADORES + " jugadores.");
        }
        quitarAusentes(reloj.getAsLong());
        sacarDeSalas(usuario);
        SACADOS_POR_INACTIVIDAD.remove(usuario);

        Sala sala = new Sala(CodigoSala.nuevo(SALAS::containsKey), mapa, capacidad, usuario);
        SALAS.put(sala.codigo, sala);
        return Resultado.ok("Partida creada.", sala.vista(usuario));
    }

    public static synchronized Resultado unirse(String usuario, String codigo) {
        quitarAusentes(reloj.getAsLong());
        Sala sala = SALAS.get(CodigoSala.normalizar(codigo));
        if (sala == null) {
            return SACADOS_POR_INACTIVIDAD.containsKey(usuario)
                    ? noDisponible(usuario, codigo)
                    : Resultado.error("No existe ninguna sala con ese código.");
        }
        if (!sala.jugadores.containsKey(usuario)) {
            if (sala.comenzada) {
                return Resultado.error(sacadoDe(usuario, codigo) ? MENSAJE_INACTIVIDAD : "La partida ya comenzó.");
            }
            if (sala.jugadores.size() >= sala.capacidad) {
                return Resultado.error("La sala ya está llena.");
            }
            sacarDeSalas(usuario);
        }
        SACADOS_POR_INACTIVIDAD.remove(usuario);
        sala.jugadores.put(usuario, reloj.getAsLong());
        sala.recordarElo(usuario);
        return Resultado.ok("Te uniste a la sala.", sala.vista(usuario));
    }

    /** Marca o desmarca al jugador como listo; si con eso ya están todos, la partida comienza. */
    public static synchronized Resultado marcarListo(String usuario, String codigo, boolean listo) {
        quitarAusentes(reloj.getAsLong());
        Sala sala = SALAS.get(CodigoSala.normalizar(codigo));
        if (sala == null || !sala.jugadores.containsKey(usuario)) {
            return noDisponible(usuario, codigo);
        }
        sala.jugadores.put(usuario, reloj.getAsLong());
        if (sala.comenzada) {
            return Resultado.ok("La partida ya comenzó.", sala.vista(usuario));
        }
        if (listo) {
            sala.listos.add(usuario);
        } else {
            sala.listos.remove(usuario);
        }
        sala.comenzarSiTodosListos();
        return Resultado.ok(sala.comenzada ? "La partida comenzó." : "Estado actualizado.", sala.vista(usuario));
    }

    /**
     * Guarda los números iniciales de quien llama y da su tablero por terminado. El tablero siempre es el del
     * propio [usuario], y una vez finalizado ya no cambia: un reintento se responde sin tocar nada.
     * Aquí solo se revisa que sean del 1 al 6 sin repetir; las reglas de cada zona del mapa las aplica la app.
     */
    public static synchronized Resultado finalizarTablero(String usuario, String codigo, String numeros) {
        return finalizarTablero(usuario, codigo, numeros, null);
    }

    /** Como el anterior, y además recuerda el [tablero] con el que empieza, por si no llega a jugar ningún turno. */
    public static synchronized Resultado finalizarTablero(String usuario, String codigo, String numeros,
                                                          String tablero) {
        quitarAusentes(reloj.getAsLong());
        Sala sala = SALAS.get(CodigoSala.normalizar(codigo));
        if (sala == null || !sala.jugadores.containsKey(usuario)) {
            return noDisponible(usuario, codigo);
        }
        sala.jugadores.put(usuario, reloj.getAsLong());
        if (!sala.comenzada) {
            return Resultado.error("La partida todavía no comienza.");
        }
        if (sala.tableros.containsKey(usuario)) {
            return Resultado.ok("Tu tablero ya estaba finalizado.", sala.vista(usuario));
        }
        List<Integer> leidos = leerNumeros(numeros);
        if (leidos == null) {
            return Resultado.error("Los números iniciales deben ser del 1 al 6, sin repetir.");
        }
        sala.tableros.put(usuario, leidos);
        sala.recordarTablero(usuario, tablero);
        sala.avanzarRonda();
        return Resultado.ok("Tablero finalizado.", sala.vista(usuario));
    }

    /**
     * El jugador ya movió o pasó en [ronda]; con [tableroLleno] ya no jugará más rondas. Un aviso de otra ronda
     * (un reintento que llegó tarde) no cuenta, para que no se dé por jugada una ronda que ni siquiera vio.
     */
    public static synchronized Resultado terminarTurno(String usuario, String codigo, int ronda, boolean tableroLleno) {
        return terminarTurno(usuario, codigo, ronda, tableroLleno, null);
    }

    /**
     * Como el anterior, y además registra la zona que completó su movimiento, si completó una. Un jugador solo
     * termina una vez cada ronda, así que tampoco puede declarar más de una zona por ronda.
     */
    public static synchronized Resultado terminarTurno(String usuario, String codigo, int ronda, boolean tableroLleno,
                                                       Integer zona) {
        return terminarTurno(usuario, codigo, ronda, tableroLleno, zona, null);
    }

    /** Como el anterior, y además recuerda cómo quedó su [tablero] tras el turno, para mostrarlo al final. */
    public static synchronized Resultado terminarTurno(String usuario, String codigo, int ronda, boolean tableroLleno,
                                                       Integer zona, String tablero) {
        quitarAusentes(reloj.getAsLong());
        Sala sala = SALAS.get(CodigoSala.normalizar(codigo));
        if (sala == null || !sala.jugadores.containsKey(usuario)) {
            return noDisponible(usuario, codigo);
        }
        sala.jugadores.put(usuario, reloj.getAsLong());
        if (ronda == 0 || ronda != sala.ronda) {
            return Resultado.ok("Esa ronda no está en juego.", sala.vista(usuario));
        }
        if (sala.terminada) {
            return Resultado.ok("La partida terminó.", sala.vista(usuario));
        }
        if (zona != null && (zona < 1 || zona > PuntosPorMapa.cantidadDeZonas(sala.mapa))) {
            return Resultado.error("Esa zona no existe.");
        }
        if (sala.jugaron.contains(usuario)) {
            return Resultado.ok("Tu turno ya estaba terminado.", sala.vista(usuario));
        }
        sala.jugaron.add(usuario);
        sala.recordarTablero(usuario, tablero);
        if (zona != null) {
            sala.zonas.computeIfAbsent(zona, nueva -> new LinkedHashMap<>()).putIfAbsent(usuario, ronda);
        }
        if (tableroLleno) {
            sala.tablerosLlenos.add(usuario);
        }
        sala.avanzarRonda();
        return Resultado.ok("Turno terminado.", sala.vista(usuario));
    }

    /**
     * Por qué [usuario] ya no está en la sala [codigo]: si lo sacaron por no consultar se le dice, una sola vez,
     * para que no lo confunda con que la partida se cerró.
     */
    private static Resultado noDisponible(String usuario, String codigo) {
        return Resultado.error(sacadoDe(usuario, codigo) ? MENSAJE_INACTIVIDAD : MENSAJE_NO_DISPONIBLE);
    }

    private static boolean sacadoDe(String usuario, String codigo) {
        return SACADOS_POR_INACTIVIDAD.remove(usuario, CodigoSala.normalizar(codigo));
    }

    /** Los números separados por comas, o null si no son exactamente del 1 al 6 sin repetir. */
    private static List<Integer> leerNumeros(String numeros) {
        try {
            List<Integer> leidos = Arrays.stream(numeros.split(",", -1)).map(Integer::valueOf).toList();
            return leidos.stream().sorted().toList().equals(NUMEROS_INICIALES) ? leidos : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Devuelve la sala tal como está ahora; cada consulta cuenta como señal de que el jugador sigue ahí. */
    public static synchronized Resultado consultar(String usuario, String codigo) {
        quitarAusentes(reloj.getAsLong());
        Sala sala = SALAS.get(CodigoSala.normalizar(codigo));
        if (sala == null || !sala.jugadores.containsKey(usuario)) {
            return noDisponible(usuario, codigo);
        }
        sala.jugadores.put(usuario, reloj.getAsLong());
        return Resultado.ok("Sala actualizada.", sala.vista(usuario));
    }

    public static synchronized Resultado salir(String usuario, String codigo) {
        Sala sala = SALAS.get(CodigoSala.normalizar(codigo));
        if (sala != null) {
            sacar(usuario, sala);
        }
        return Resultado.ok("Saliste de la partida.", null);
    }

    /**
     * Quien cerró la app o perdió la conexión deja de consultar: su lugar se libera para que no quede ocupado para
     * siempre. En la sala de espera se le espera más; en una partida en juego cuenta pronto como abandono.
     */
    static synchronized void quitarAusentes(long ahora) {
        for (Sala sala : List.copyOf(SALAS.values())) {
            long limite = ahora - (sala.comenzada && !sala.terminada ? SIN_CONTACTO_EN_PARTIDA_MS : SIN_CONTACTO_MAX_MS);
            for (Map.Entry<String, Long> jugador : Map.copyOf(sala.jugadores).entrySet()) {
                String usuario = jugador.getKey();
                // En la sala de espera, perder la sesión basta: quien se desconectó no frena el comienzo.
                boolean sinSesion = !sala.comenzada && !conectado.test(usuario);
                if ((jugador.getValue() < limite || sinSesion) && SALAS.containsKey(sala.codigo)) {
                    sacar(usuario, sala);
                    SACADOS_POR_INACTIVIDAD.put(usuario, sala.codigo);
                }
            }
        }
    }

    /** Quien cierra sesión deja la sala en la que esté, como si hubiera pulsado salir. */
    public static synchronized void abandonar(String usuario) {
        sacarDeSalas(usuario);
    }

    /** Un jugador está en una sola sala a la vez. */
    private static void sacarDeSalas(String usuario) {
        List.copyOf(SALAS.values()).forEach(sala -> sacar(usuario, sala));
    }

    private static void sacar(String usuario, Sala sala) {
        if (sala.anfitrion.equals(usuario) && !sala.comenzada) {
            SALAS.remove(sala.codigo);
        } else if (sala.jugadores.remove(usuario) != null) {
            sala.listos.remove(usuario);
            sala.tableros.remove(usuario);
            sala.jugaron.remove(usuario);
            sala.tablerosLlenos.remove(usuario);
            if (sala.jugadores.isEmpty()) {
                SALAS.remove(sala.codigo);
                return;
            }
            // Si el que se fue era el único al que se esperaba, ya no hay por qué seguir esperando.
            sala.comenzarSiTodosListos();
            sala.terminarSiQuedaUno();
            sala.avanzarRonda();
        }
    }
}
