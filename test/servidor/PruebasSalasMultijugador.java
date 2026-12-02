package servidor;

import static servidor.Pruebas.caso;
import static servidor.Pruebas.cierto;
import static servidor.Pruebas.iguales;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

final class PruebasSalasMultijugador {
    private static final long TRAS_AUSENCIA = SalasMultijugador.SIN_CONTACTO_MAX_MS + 60_000L;
    private static final String ORDEN = "1,2,3,4,5,6";
    private static final String OTRO_ORDEN = "6,5,4,3,2,1";

    private PruebasSalasMultijugador() {}

    private static String crear(String anfitrion, int capacidad) {
        return SalasMultijugador.crear(anfitrion, 1, capacidad).sala().codigo();
    }

    private static List<String> jugadores(String usuario, String codigo) {
        return SalasMultijugador.consultar(usuario, codigo).sala().jugadores();
    }

    private static SalasMultijugador.Vista sala(String usuario, String codigo) {
        return SalasMultijugador.consultar(usuario, codigo).sala();
    }

    /** Sala de [anfitrion] con un invitado ("b" + el resto del nombre), ya comenzada porque ambos confirmaron. */
    private static String comenzada(String anfitrion, int capacidad) {
        String invitado = "b" + anfitrion.substring(1);
        String codigo = crear(anfitrion, capacidad);
        SalasMultijugador.unirse(invitado, codigo);
        SalasMultijugador.marcarListo(invitado, codigo, true);
        SalasMultijugador.marcarListo(anfitrion, codigo, true);
        return codigo;
    }

    /** Partida comenzada de [anfitrion] y su invitado, con ambos tableros finalizados: ya va en la ronda 1. */
    private static String enJuego(String anfitrion, int capacidad) {
        String codigo = comenzada(anfitrion, capacidad);
        SalasMultijugador.finalizarTablero(anfitrion, codigo, ORDEN);
        SalasMultijugador.finalizarTablero("b" + anfitrion.substring(1), codigo, OTRO_ORDEN);
        return codigo;
    }

    private static String enJuegoDeTres(String anfitrion, String segundo, String tercero) {
        String codigo = crear(anfitrion, 3);
        SalasMultijugador.unirse(segundo, codigo);
        SalasMultijugador.unirse(tercero, codigo);
        for (String jugador : List.of(anfitrion, segundo, tercero)) {
            SalasMultijugador.marcarListo(jugador, codigo, true);
        }
        for (String jugador : List.of(anfitrion, segundo, tercero)) {
            SalasMultijugador.finalizarTablero(jugador, codigo, ORDEN);
        }
        return codigo;
    }

    private static void completar(String usuario, String codigo, int zona) {
        SalasMultijugador.terminarTurno(usuario, codigo, sala(usuario, codigo).ronda(), false, zona);
    }

    /** Una ronda en la que cada jugador completa la zona indicada, o solo juega si es 0. */
    private static void ronda(String codigo, String a, int zonaA, String b, int zonaB) {
        if (zonaA > 0) completar(a, codigo, zonaA); else jugar(a, codigo);
        if (zonaB > 0) completar(b, codigo, zonaB); else jugar(b, codigo);
    }

    /**
     * La misma partida que test/partidas_por_jugadores_test.dart de brilliantdart, con [cantidad] jugadores en el
     * Mapa 1: j1 gana el 1.º lugar de las zonas 1, 3, 9 y 4 (8 + 7 + 7 + 6), una por ronda, y el jugador i completa
     * la zona 1 en la ronda i. Devuelve el código de la sala, ya terminada.
     */
    private static String partidaDe(int cantidad, String prefijo) {
        List<String> nombres = new ArrayList<>();
        for (int i = 1; i <= cantidad; i++) {
            nombres.add(prefijo + "j" + i);
        }
        String codigo = SalasMultijugador.crear(nombres.get(0), 1, cantidad).sala().codigo();
        nombres.stream().skip(1).forEach(nombre -> SalasMultijugador.unirse(nombre, codigo));
        nombres.forEach(nombre -> SalasMultijugador.marcarListo(nombre, codigo, true));
        nombres.forEach(nombre -> SalasMultijugador.finalizarTablero(nombre, codigo, ORDEN));

        List<Integer> zonasDeJ1 = List.of(1, 3, 9, 4);
        int fin = Puntuacion.metaPara(cantidad) > 22 ? 4 : 3;
        for (int ronda = 1; ronda <= fin; ronda++) {
            iguales(ronda, sala(nombres.get(0), codigo).ronda());
            for (int i = 1; i <= cantidad; i++) {
                String jugador = nombres.get(i - 1);
                if (ronda == fin && i == cantidad) {
                    // Falta solo el último: aunque j1 ya llegó, la ronda no ha terminado.
                    cierto(!sala(jugador, codigo).terminada(), "terminó antes de acabar la ronda");
                }
                Integer zona = i == 1 ? zonasDeJ1.get(ronda - 1) : i == ronda ? Integer.valueOf(1) : null;
                SalasMultijugador.terminarTurno(jugador, codigo, ronda, false, zona);
            }
        }
        return codigo;
    }

    /** Hace que el servidor crea que ya pasaron [segundos] desde el comienzo de la prueba. */
    private static void aLos(long segundos) {
        long desfase = segundos * 1000L;
        SalasMultijugador.reloj = () -> System.currentTimeMillis() + desfase;
    }

    /** Corre una prueba que mueve el reloj y lo deja como estaba al terminar. */
    private static void conReloj(String nombre, Runnable prueba) {
        caso(nombre, () -> {
            try {
                prueba.run();
            } finally {
                SalasMultijugador.reloj = System::currentTimeMillis;
            }
        });
    }

    /** Corre una prueba que cambia quién tiene sesión, y devuelve a todos la suya al terminar. */
    private static void conSesiones(String nombre, Runnable prueba) {
        caso(nombre, () -> {
            try {
                prueba.run();
            } finally {
                SalasMultijugador.conectado = usuario -> true;
            }
        });
    }

    /** Desde ahora, [sinSesion] ya no envían latidos. */
    private static void pierdenSesion(Set<String> sinSesion) {
        SalasMultijugador.conectado = usuario -> !sinSesion.contains(usuario);
    }

    private static String mensajeAl(String usuario, String codigo) {
        return SalasMultijugador.consultar(usuario, codigo).mensaje();
    }

    /** [ausente] deja de consultar y los otros dos siguen: a los 65 s ya lo sacaron. */
    private static void dejaDeConsultar(String codigo, String a, String b) {
        aLos(45);
        sala(a, codigo);
        sala(b, codigo);
        aLos(65);
        sala(a, codigo);
    }

    private static void jugar(String usuario, String codigo) {
        SalasMultijugador.terminarTurno(usuario, codigo, sala(usuario, codigo).ronda(), false);
    }

    static void ejecutar() {
        caso("Solo se aceptan de 2 a 6 jugadores", () -> {
            cierto(!SalasMultijugador.crear("a1", 1, 1).exito(), "aceptó 1 jugador");
            cierto(!SalasMultijugador.crear("a1", 1, 7).exito(), "aceptó 7 jugadores");
            cierto(SalasMultijugador.crear("a1", 1, 2).exito(), "rechazó 2 jugadores");
            cierto(SalasMultijugador.crear("a1", 1, 6).exito(), "rechazó 6 jugadores");
        });

        caso("Solo se aceptan los mapas del 1 al 4", () -> {
            cierto(!SalasMultijugador.crear("a2", 0, 2).exito(), "aceptó el mapa 0");
            cierto(!SalasMultijugador.crear("a2", 5, 2).exito(), "aceptó el mapa 5");
            cierto(SalasMultijugador.crear("a2", 4, 2).exito(), "rechazó el mapa 4");
        });

        caso("El creador entra como anfitrión con lo que eligió", () -> {
            var sala = SalasMultijugador.crear("a3", 3, 4).sala();
            iguales("a3", sala.anfitrion());
            iguales(List.of("a3"), sala.jugadores());
            iguales(3, sala.mapa());
            iguales(4, sala.capacidad());
        });

        caso("Los jugadores aparecen en orden de llegada", () -> {
            String codigo = crear("a4", 4);
            SalasMultijugador.unirse("b4", codigo);
            SalasMultijugador.unirse("c4", codigo);
            iguales(List.of("a4", "b4", "c4"), jugadores("a4", codigo));
        });

        caso("El código sirve en minúsculas y con espacios", () -> {
            String codigo = crear("a5", 2);
            cierto(SalasMultijugador.unirse("b5", " " + codigo.toLowerCase(Locale.ROOT) + " ").exito(), "no entró");
        });

        caso("Un código inexistente se rechaza", () ->
                iguales("No existe ninguna sala con ese código.", SalasMultijugador.unirse("a6", "------").mensaje()));

        caso("Una sala llena no acepta a nadie más", () -> {
            String codigo = crear("a7", 2);
            SalasMultijugador.unirse("b7", codigo);
            iguales("La sala ya está llena.", SalasMultijugador.unirse("c7", codigo).mensaje());
        });

        caso("Volver a unirse no ocupa otro lugar, aunque la sala esté llena", () -> {
            String codigo = crear("a8", 2);
            SalasMultijugador.unirse("b8", codigo);
            cierto(SalasMultijugador.unirse("b8", codigo).exito(), "rechazó a quien ya estaba");
            iguales(List.of("a8", "b8"), jugadores("a8", codigo));
        });

        caso("Quien no está en la sala no puede consultarla", () -> {
            String codigo = crear("a9", 2);
            cierto(!SalasMultijugador.consultar("intruso", codigo).exito(), "dejó consultar a un extraño");
        });

        caso("Al salir un invitado se libera su lugar", () -> {
            String codigo = crear("a10", 2);
            SalasMultijugador.unirse("b10", codigo);
            SalasMultijugador.salir("b10", codigo);
            cierto(SalasMultijugador.unirse("c10", codigo).exito(), "no se liberó el lugar");
        });

        caso("Si el anfitrión sale la sala se cierra para todos", () -> {
            String codigo = crear("a11", 2);
            SalasMultijugador.unirse("b11", codigo);
            SalasMultijugador.salir("a11", codigo);
            cierto(!SalasMultijugador.consultar("b11", codigo).exito(), "la sala siguió abierta");
        });

        caso("Salir de una sala que ya no existe no es un error", () ->
                cierto(SalasMultijugador.salir("a12", "------").exito(), "falló al salir"));

        caso("Un jugador está en una sola sala a la vez", () -> {
            String primera = crear("a13", 3);
            String segunda = crear("b13", 3);
            SalasMultijugador.unirse("c13", primera);
            SalasMultijugador.unirse("c13", segunda);
            iguales(List.of("a13"), jugadores("a13", primera));
            iguales(List.of("b13", "c13"), jugadores("b13", segunda));
        });

        caso("Si la nueva sala está llena se conserva el lugar en la anterior", () -> {
            String primera = crear("a14", 3);
            String llena = crear("b14", 2);
            SalasMultijugador.unirse("c14", primera);
            SalasMultijugador.unirse("d14", llena);
            cierto(!SalasMultijugador.unirse("c14", llena).exito(), "entró a una sala llena");
            iguales(List.of("a14", "c14"), jugadores("a14", primera));
        });

        caso("Crear otra sala cierra la que el anfitrión tenía", () -> {
            String anterior = crear("a15", 2);
            crear("a15", 2);
            cierto(!SalasMultijugador.consultar("a15", anterior).exito(), "la sala anterior siguió abierta");
        });

        caso("Nadie se pasa del cupo aunque entren todos a la vez", () -> {
            String codigo = crear("a16", 6);
            ExecutorService hilos = Executors.newFixedThreadPool(16);
            List<Callable<Boolean>> entradas = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                String usuario = "carrera" + i;
                entradas.add(() -> SalasMultijugador.unirse(usuario, codigo).exito());
            }
            int aceptados = 0;
            for (Future<Boolean> entrada : hilos.invokeAll(entradas)) {
                aceptados += entrada.get() ? 1 : 0;
            }
            hilos.shutdown();
            iguales(5, aceptados);
            iguales(6, jugadores("a16", codigo).size());
        });

        caso("Un jugador que sigue consultando no se considera ausente", () -> {
            String codigo = crear("a17", 2);
            SalasMultijugador.quitarAusentes(System.currentTimeMillis() + SalasMultijugador.SIN_CONTACTO_MAX_MS - 60_000L);
            cierto(SalasMultijugador.consultar("a17", codigo).exito(), "se quitó antes de tiempo");
        });

        caso("Una sala nueva todavía no ha comenzado", () ->
                cierto(!SalasMultijugador.crear("a19", 1, 2).sala().comenzada(), "nació comenzada"));

        caso("Al entrar nadie está listo", () -> {
            String codigo = crear("a20", 3);
            SalasMultijugador.unirse("b20", codigo);
            iguales(List.of(), sala("a20", codigo).listos());
        });

        caso("Quien se marca listo aparece así para todos", () -> {
            String codigo = crear("a27", 3);
            SalasMultijugador.unirse("b27", codigo);
            SalasMultijugador.unirse("c27", codigo);
            SalasMultijugador.marcarListo("c27", codigo, true);
            SalasMultijugador.marcarListo("a27", codigo, true);
            iguales(List.of("a27", "c27"), sala("b27", codigo).listos());
        });

        caso("Mientras falte alguien por confirmar no comienza", () -> {
            String codigo = crear("a21", 3);
            SalasMultijugador.unirse("b21", codigo);
            SalasMultijugador.unirse("c21", codigo);
            SalasMultijugador.marcarListo("a21", codigo, true);
            SalasMultijugador.marcarListo("b21", codigo, true);
            cierto(!sala("c21", codigo).comenzada(), "comenzó sin c21");
        });

        caso("Cuando todos están listos comienza sola", () -> {
            String codigo = crear("a22", 3);
            SalasMultijugador.unirse("b22", codigo);
            SalasMultijugador.marcarListo("b22", codigo, true);
            var ultimo = SalasMultijugador.marcarListo("a22", codigo, true);
            iguales("La partida comenzó.", ultimo.mensaje());
            cierto(ultimo.sala().comenzada(), "no comenzó");
            cierto(sala("b22", codigo).comenzada(), "el invitado no lo ve");
        });

        caso("A solas no comienza aunque el anfitrión esté listo", () -> {
            String codigo = crear("a23", 2);
            SalasMultijugador.marcarListo("a23", codigo, true);
            cierto(!sala("a23", codigo).comenzada(), "comenzó con un solo jugador");
        });

        caso("Quien se desmarca vuelve a hacer esperar a los demás", () -> {
            String codigo = crear("a24", 2);
            SalasMultijugador.unirse("b24", codigo);
            SalasMultijugador.marcarListo("b24", codigo, true);
            SalasMultijugador.marcarListo("b24", codigo, false);
            SalasMultijugador.marcarListo("a24", codigo, true);
            iguales(List.of("a24"), sala("a24", codigo).listos());
            cierto(!sala("a24", codigo).comenzada(), "comenzó sin b24");
        });

        caso("Si llega alguien nuevo también debe confirmar", () -> {
            String codigo = crear("a25", 3);
            SalasMultijugador.unirse("b25", codigo);
            SalasMultijugador.marcarListo("b25", codigo, true);
            SalasMultijugador.unirse("c25", codigo);
            SalasMultijugador.marcarListo("a25", codigo, true);
            cierto(!sala("a25", codigo).comenzada(), "comenzó sin c25");
            SalasMultijugador.marcarListo("c25", codigo, true);
            cierto(sala("a25", codigo).comenzada(), "no comenzó con todos listos");
        });

        caso("Si sale el único que faltaba comienza con los demás", () -> {
            String codigo = crear("a26", 3);
            SalasMultijugador.unirse("b26", codigo);
            SalasMultijugador.unirse("c26", codigo);
            SalasMultijugador.marcarListo("a26", codigo, true);
            SalasMultijugador.marcarListo("b26", codigo, true);
            SalasMultijugador.salir("c26", codigo);
            cierto(sala("a26", codigo).comenzada(), "no comenzó al irse c26");
        });

        caso("Quien sale pierde su confirmación", () -> {
            String codigo = crear("a28", 3);
            SalasMultijugador.unirse("b28", codigo);
            SalasMultijugador.unirse("c28", codigo);
            SalasMultijugador.marcarListo("b28", codigo, true);
            SalasMultijugador.salir("b28", codigo);
            SalasMultijugador.unirse("b28", codigo);
            iguales(List.of(), sala("a28", codigo).listos());
        });

        caso("Quien no está en la sala no puede marcarse listo", () -> {
            String codigo = crear("a29", 2);
            iguales("Esta partida ya no está disponible.",
                    SalasMultijugador.marcarListo("intruso", codigo, true).mensaje());
        });

        caso("Nadie nuevo entra a una partida que ya comenzó", () -> {
            String codigo = comenzada("a30", 4);
            iguales("La partida ya comenzó.", SalasMultijugador.unirse("c30", codigo).mensaje());
            iguales(List.of("a30", "b30"), jugadores("a30", codigo));
        });

        caso("Quien ya estaba dentro puede volver aunque haya comenzado", () -> {
            String codigo = comenzada("a31", 2);
            cierto(SalasMultijugador.unirse("b31", codigo).exito(), "no dejó volver a b31");
            iguales(List.of("a31", "b31"), jugadores("a31", codigo));
        });

        caso("Quien sale de una partida comenzada ya no puede volver", () -> {
            String codigo = comenzada("a32", 3);
            SalasMultijugador.salir("b32", codigo);
            iguales("La partida ya comenzó.", SalasMultijugador.unirse("b32", codigo).mensaje());
        });

        caso("Ya comenzada nadie puede desmarcarse", () -> {
            String codigo = comenzada("a33", 2);
            cierto(SalasMultijugador.marcarListo("b33", codigo, false).exito(), "falló al desmarcarse");
            cierto(sala("a33", codigo).comenzada(), "la partida dejó de estar comenzada");
            iguales(List.of("a33", "b33"), sala("a33", codigo).listos());
        });

        caso("Al comenzar nadie ha finalizado su tablero", () -> {
            var vista = sala("a34", comenzada("a34", 2));
            iguales(List.of(), vista.finalizados());
            cierto(!vista.configurada(), "ya estaba configurada");
            iguales(List.of(), vista.miTablero());
        });

        caso("Antes de comenzar no se puede finalizar el tablero", () -> {
            String codigo = crear("a35", 2);
            iguales("La partida todavía no comienza.",
                    SalasMultijugador.finalizarTablero("a35", codigo, ORDEN).mensaje());
        });

        caso("Sin todos los tableros los dados no se liberan", () -> {
            String codigo = comenzada("a36", 2);
            var vista = SalasMultijugador.finalizarTablero("a36", codigo, ORDEN).sala();
            iguales(List.of("a36"), vista.finalizados());
            cierto(!vista.configurada(), "se configuró con un tablero pendiente");
        });

        caso("Con todos los tableros finalizados la partida queda configurada", () -> {
            String codigo = comenzada("a37", 2);
            SalasMultijugador.finalizarTablero("a37", codigo, ORDEN);
            var vista = SalasMultijugador.finalizarTablero("b37", codigo, OTRO_ORDEN).sala();
            iguales(List.of("a37", "b37"), vista.finalizados());
            cierto(vista.configurada(), "no quedó configurada");
            cierto(sala("a37", codigo).configurada(), "el otro jugador no lo ve");
        });

        caso("Cada jugador conserva su propio orden y no ve el ajeno", () -> {
            String codigo = comenzada("a38", 2);
            SalasMultijugador.finalizarTablero("a38", codigo, ORDEN);
            iguales(List.of(), sala("b38", codigo).miTablero());
            SalasMultijugador.finalizarTablero("b38", codigo, OTRO_ORDEN);
            iguales(List.of(1, 2, 3, 4, 5, 6), sala("a38", codigo).miTablero());
            iguales(List.of(6, 5, 4, 3, 2, 1), sala("b38", codigo).miTablero());
        });

        caso("Un tablero finalizado ya no cambia", () -> {
            String codigo = comenzada("a39", 3);
            SalasMultijugador.finalizarTablero("a39", codigo, ORDEN);
            cierto(SalasMultijugador.finalizarTablero("a39", codigo, OTRO_ORDEN).exito(), "el reintento falló");
            iguales(List.of(1, 2, 3, 4, 5, 6), sala("a39", codigo).miTablero());
        });

        caso("Quien no está en la sala no puede finalizar", () -> {
            String codigo = comenzada("a40", 2);
            iguales("Esta partida ya no está disponible.",
                    SalasMultijugador.finalizarTablero("intruso", codigo, ORDEN).mensaje());
            iguales(List.of(), sala("a40", codigo).finalizados());
        });

        caso("Solo se aceptan los números del 1 al 6 sin repetir", () -> {
            String codigo = comenzada("a41", 2);
            for (String malo : List.of("", "1,2,3", "1,1,2,3,4,5", "0,1,2,3,4,5", "2,3,4,5,6,7", "1,2,3,4,5,x",
                    "1,2,3,4,5,6,6")) {
                cierto(!SalasMultijugador.finalizarTablero("a41", codigo, malo).exito(), "aceptó " + malo);
            }
            iguales(List.of(), sala("a41", codigo).finalizados());
        });

        caso("Si se va el único que faltaba, los demás ya no esperan", () -> {
            String codigo = comenzada("a42", 2);
            SalasMultijugador.finalizarTablero("a42", codigo, ORDEN);
            SalasMultijugador.salir("b42", codigo);
            cierto(sala("a42", codigo).configurada(), "siguió esperando a quien se fue");
        });

        caso("No hay dados mientras falte un tablero", () -> {
            String codigo = comenzada("a43", 2);
            SalasMultijugador.finalizarTablero("a43", codigo, ORDEN);
            var vista = sala("a43", codigo);
            iguales(0, vista.ronda());
            iguales(List.of(), vista.dados());
        });

        caso("Con el último tablero el sistema lanza los dados solo", () -> {
            var vista = sala("a44", enJuego("a44", 2));
            iguales(1, vista.ronda());
            iguales(2, vista.dados().size());
        });

        caso("Todos los jugadores ven exactamente el mismo resultado", () -> {
            String codigo = enJuegoDeTres("a45", "b45", "c45");
            var dados = sala("a45", codigo).dados();
            iguales(dados, sala("b45", codigo).dados());
            iguales(dados, sala("c45", codigo).dados());
        });

        caso("Consultar no vuelve a lanzar los dados", () -> {
            String codigo = enJuego("a46", 2);
            var primera = sala("a46", codigo);
            for (int i = 0; i < 20; i++) {
                iguales(primera.dados(), sala("b46", codigo).dados());
            }
            iguales(1, sala("a46", codigo).ronda());
        });

        caso("Los dados siempre valen del 1 al 6", () -> {
            String codigo = enJuego("a47", 2);
            for (int i = 0; i < 200; i++) {
                for (int dado : sala("a47", codigo).dados()) {
                    cierto(dado >= 1 && dado <= 6, "salió un " + dado);
                }
                jugar("a47", codigo);
                jugar("b47", codigo);
            }
            iguales(201, sala("a47", codigo).ronda());
        });

        caso("La ronda no avanza hasta que todos jugaron", () -> {
            String codigo = enJuego("a48", 2);
            var antes = sala("a48", codigo);
            jugar("a48", codigo);
            var despues = sala("b48", codigo);
            iguales(1, despues.ronda());
            iguales(antes.dados(), despues.dados());
            iguales(List.of("a48"), despues.jugaron());
        });

        caso("Cuando juega el último se lanza la siguiente ronda", () -> {
            String codigo = enJuego("a49", 2);
            jugar("a49", codigo);
            jugar("b49", codigo);
            var vista = sala("a49", codigo);
            iguales(2, vista.ronda());
            iguales(List.of(), vista.jugaron());
        });

        caso("Avisar dos veces no juega por los demás", () -> {
            String codigo = enJuego("a50", 2);
            SalasMultijugador.terminarTurno("a50", codigo, 1, false);
            SalasMultijugador.terminarTurno("a50", codigo, 1, false);
            iguales(1, sala("a50", codigo).ronda());
        });

        caso("Un aviso de otra ronda no cuenta", () -> {
            String codigo = enJuego("a51", 2);
            jugar("a51", codigo);
            jugar("b51", codigo);
            cierto(SalasMultijugador.terminarTurno("a51", codigo, 1, false).exito(), "rechazó el reintento");
            SalasMultijugador.terminarTurno("a51", codigo, 9, false);
            iguales(List.of(), sala("a51", codigo).jugaron());
        });

        caso("Antes de la primera ronda no se puede terminar un turno", () -> {
            String codigo = comenzada("a52", 2);
            SalasMultijugador.terminarTurno("a52", codigo, 0, false);
            iguales(List.of(), sala("a52", codigo).jugaron());
        });

        caso("Quien no está en la partida no puede terminar un turno", () -> {
            String codigo = enJuego("a53", 2);
            iguales("Esta partida ya no está disponible.",
                    SalasMultijugador.terminarTurno("intruso", codigo, 1, false).mensaje());
            iguales(List.of(), sala("a53", codigo).jugaron());
        });

        caso("Si se va el único que faltaba se lanza la siguiente ronda", () -> {
            String codigo = enJuegoDeTres("a54", "b54", "c54");
            jugar("a54", codigo);
            jugar("b54", codigo);
            SalasMultijugador.salir("c54", codigo);
            iguales(2, sala("a54", codigo).ronda());
        });

        caso("Quien llenó su tablero ya no hace esperar a los demás", () -> {
            String codigo = enJuego("a55", 2);
            SalasMultijugador.terminarTurno("a55", codigo, 1, true);
            jugar("b55", codigo);
            iguales(2, sala("b55", codigo).ronda());
            iguales(List.of("a55"), sala("b55", codigo).jugaron());
            jugar("b55", codigo);
            iguales(3, sala("b55", codigo).ronda());
        });

        caso("Con todos los tableros llenos no se lanza más", () -> {
            String codigo = enJuego("a56", 2);
            SalasMultijugador.terminarTurno("a56", codigo, 1, true);
            SalasMultijugador.terminarTurno("b56", codigo, 1, true);
            iguales(1, sala("a56", codigo).ronda());
        });

        caso("Si el anfitrión sale de una partida comenzada, sigue para los demás", () -> {
            String codigo = enJuegoDeTres("a57", "b57", "c57");
            SalasMultijugador.salir("a57", codigo);
            iguales(List.of("b57", "c57"), jugadores("b57", codigo));
            iguales(1, sala("c57", codigo).ronda());
        });

        caso("Si el anfitrión era el único que faltaba se lanza la siguiente ronda", () -> {
            String codigo = enJuegoDeTres("a58", "b58", "c58");
            jugar("b58", codigo);
            jugar("c58", codigo);
            SalasMultijugador.salir("a58", codigo);
            iguales(2, sala("b58", codigo).ronda());
        });

        caso("Si el anfitrión sale mientras colocan los números, no se les espera", () -> {
            // Con tres: con dos, quien queda ya ganaría por abandono.
            String codigo = crear("a59", 3);
            SalasMultijugador.unirse("b59", codigo);
            SalasMultijugador.unirse("c59", codigo);
            for (String jugador : List.of("a59", "b59", "c59")) {
                SalasMultijugador.marcarListo(jugador, codigo, true);
            }
            SalasMultijugador.finalizarTablero("b59", codigo, ORDEN);
            SalasMultijugador.finalizarTablero("c59", codigo, ORDEN);
            SalasMultijugador.salir("a59", codigo);
            var vista = sala("b59", codigo);
            cierto(vista.configurada(), "siguió esperando al anfitrión");
            iguales(1, vista.ronda());
        });

        caso("El anfitrión que sale de una partida comenzada ya no puede volver", () -> {
            String codigo = enJuego("a60", 2);
            SalasMultijugador.salir("a60", codigo);
            iguales("La partida ya comenzó.", SalasMultijugador.unirse("a60", codigo).mensaje());
            cierto(!SalasMultijugador.consultar("a60", codigo).exito(), "siguió viendo la partida");
        });

        caso("Crear otra sala no cierra la partida comenzada que el anfitrión dejó", () -> {
            String codigo = enJuego("a61", 2);
            SalasMultijugador.crear("a61", 1, 2);
            iguales(List.of("b61"), jugadores("b61", codigo));
        });

        caso("Cuando sale el último jugador la partida desaparece", () -> {
            String codigo = enJuego("a62", 2);
            SalasMultijugador.salir("a62", codigo);
            SalasMultijugador.salir("b62", codigo);
            iguales("No existe ninguna sala con ese código.", SalasMultijugador.unirse("b62", codigo).mensaje());
        });

        caso("Insistir no provoca un lanzamiento mientras otros juegan", () -> {
            String codigo = enJuegoDeTres("a64", "b64", "c64");
            var dados = sala("a64", codigo).dados();
            for (int i = 0; i < 5; i++) {
                SalasMultijugador.terminarTurno("a64", codigo, 1, false);
            }
            SalasMultijugador.terminarTurno("a64", codigo, 2, false);
            var vista = sala("b64", codigo);
            iguales(1, vista.ronda());
            iguales(dados, vista.dados());
            iguales(List.of("a64"), vista.jugaron());
        });

        caso("Ninguna otra acción de un jugador lanza los dados", () -> {
            String codigo = enJuegoDeTres("a65", "b65", "c65");
            var dados = sala("a65", codigo).dados();
            SalasMultijugador.finalizarTablero("a65", codigo, ORDEN);
            SalasMultijugador.marcarListo("a65", codigo, true);
            SalasMultijugador.marcarListo("a65", codigo, false);
            SalasMultijugador.unirse("a65", codigo);
            SalasMultijugador.salir("intruso", codigo);
            var vista = sala("a65", codigo);
            iguales(1, vista.ronda());
            iguales(dados, vista.dados());
        });

        caso("Declarar lleno el propio tablero no juega por los demás", () -> {
            String codigo = enJuegoDeTres("a66", "b66", "c66");
            SalasMultijugador.terminarTurno("a66", codigo, 1, true);
            iguales(1, sala("b66", codigo).ronda());
        });

        caso("Si se va quien ya jugó, se sigue esperando a los que faltan", () -> {
            String codigo = enJuegoDeTres("a67", "b67", "c67");
            jugar("b67", codigo);
            SalasMultijugador.salir("b67", codigo);
            var vista = sala("a67", codigo);
            iguales(1, vista.ronda());
            iguales(List.of(), vista.jugaron());
            jugar("a67", codigo);
            iguales(1, sala("c67", codigo).ronda());
            jugar("c67", codigo);
            iguales(2, sala("a67", codigo).ronda());
        });

        caso("El mismo procedimiento se repite ronda tras ronda", () -> {
            String codigo = enJuegoDeTres("a68", "b68", "c68");
            for (int ronda = 1; ronda <= 10; ronda++) {
                final int esperada = ronda;
                var dados = sala("a68", codigo).dados();
                jugar("c68", codigo);
                iguales(List.of("c68"), sala("a68", codigo).jugaron());
                jugar("a68", codigo);
                iguales(List.of("a68", "c68"), sala("b68", codigo).jugaron());
                iguales(esperada, sala("b68", codigo).ronda());
                iguales(dados, sala("b68", codigo).dados());
                jugar("b68", codigo);
                var nueva = sala("c68", codigo);
                iguales(esperada + 1, nueva.ronda());
                iguales(List.of(), nueva.jugaron());
                iguales(nueva.dados(), sala("a68", codigo).dados());
                iguales(nueva.dados(), sala("b68", codigo).dados());
            }
        });

        caso("Al empezar no hay ninguna zona registrada", () ->
                iguales(Map.of(), sala("a69", enJuego("a69", 2)).zonas()));

        caso("Se registra en qué ronda completó la zona, y todos lo ven", () -> {
            String codigo = enJuego("a70", 2);
            jugar("a70", codigo);
            jugar("b70", codigo);
            completar("a70", codigo, 3);
            iguales(Map.of(3, Map.of("a70", 2)), sala("b70", codigo).zonas());
        });

        caso("El registro guarda el orden de finalización por rondas", () -> {
            String codigo = enJuegoDeTres("a71", "b71", "c71");
            completar("a71", codigo, 3);
            jugar("b71", codigo);
            jugar("c71", codigo);
            completar("b71", codigo, 3);
            jugar("a71", codigo);
            jugar("c71", codigo);
            completar("c71", codigo, 3);
            iguales(Map.of(3, Map.of("a71", 1, "b71", 2, "c71", 3)), sala("a71", codigo).zonas());
        });

        caso("Quienes completan la zona en la misma ronda quedan empatados", () -> {
            String codigo = enJuegoDeTres("a72", "b72", "c72");
            completar("c72", codigo, 3);
            completar("a72", codigo, 3);
            iguales(Map.of(3, Map.of("a72", 1, "c72", 1)), sala("b72", codigo).zonas());
        });

        caso("Cada zona tiene su propio registro", () -> {
            String codigo = enJuego("a73", 2);
            completar("a73", codigo, 3);
            completar("b73", codigo, 5);
            iguales(Map.of(3, Map.of("a73", 1), 5, Map.of("b73", 1)), sala("a73", codigo).zonas());
        });

        caso("Una zona ya completada conserva su primera ronda", () -> {
            String codigo = enJuego("a74", 2);
            completar("a74", codigo, 3);
            jugar("b74", codigo);
            completar("a74", codigo, 3);
            iguales(Map.of(3, Map.of("a74", 1)), sala("a74", codigo).zonas());
        });

        caso("No se pueden declarar dos zonas en la misma ronda", () -> {
            String codigo = enJuego("a75", 2);
            completar("a75", codigo, 3);
            completar("a75", codigo, 5);
            iguales(Map.of(3, Map.of("a75", 1)), sala("b75", codigo).zonas());
        });

        caso("Una zona avisada para otra ronda no se registra", () -> {
            String codigo = enJuego("a76", 2);
            SalasMultijugador.terminarTurno("a76", codigo, 7, false, 3);
            iguales(Map.of(), sala("a76", codigo).zonas());
        });

        caso("Quien no está en la partida no registra zonas", () -> {
            String codigo = enJuego("a77", 2);
            cierto(!SalasMultijugador.terminarTurno("intruso", codigo, 1, false, 3).exito(), "aceptó al intruso");
            iguales(Map.of(), sala("a77", codigo).zonas());
        });

        caso("Una zona que no existe se rechaza y el turno no cuenta", () -> {
            String codigo = enJuego("a78", 2);
            for (int zona : List.of(0, -1, 50)) {
                iguales("Esa zona no existe.", SalasMultijugador.terminarTurno("a78", codigo, 1, false, zona).mensaje());
            }
            iguales(List.of(), sala("a78", codigo).jugaron());
            iguales(Map.of(), sala("a78", codigo).zonas());
        });

        caso("Si un jugador sale, su lugar queda ocupado", () -> {
            String codigo = enJuegoDeTres("a79", "b79", "c79");
            completar("b79", codigo, 3);
            jugar("a79", codigo);
            jugar("c79", codigo);
            SalasMultijugador.salir("b79", codigo);
            completar("c79", codigo, 3);
            iguales(Map.of(3, Map.of("b79", 1, "c79", 2)), sala("a79", codigo).zonas());
        });

        caso("Si el anfitrión sale, su lugar también queda ocupado", () -> {
            String codigo = enJuego("a80", 2);
            completar("a80", codigo, 3);
            SalasMultijugador.salir("a80", codigo);
            iguales(Map.of(3, Map.of("a80", 1)), sala("b80", codigo).zonas());
        });

        // En el Mapa 1 la zona 1 es la amarilla (8), la 3 azul (7), la 4 morada (6), la 6 roja (6),
        // la 8 roja (6) y la 9 azul (7). Ganar las cuatro primeras da 27 puntos.

        caso("Antes de comenzar no hay meta", () -> iguales(0, sala("a81", crear("a81", 2)).meta()));

        caso("La meta depende de cuántos empezaron", () -> {
            iguales(26, sala("a82", enJuego("a82", 2)).meta());
            iguales(24, sala("a83", enJuegoDeTres("a83", "b83", "c83")).meta());
        });

        caso("Si alguien sale, la meta sigue siendo la del comienzo", () -> {
            String codigo = enJuegoDeTres("a84", "b84", "c84");
            SalasMultijugador.salir("b84", codigo);
            SalasMultijugador.salir("c84", codigo);
            iguales(24, sala("a84", codigo).meta());
        });

        caso("Quien llega a la meta gana al terminar la ronda", () -> {
            String codigo = enJuego("a85", 2);
            ronda(codigo, "a85", 1, "b85", 0);
            ronda(codigo, "a85", 3, "b85", 0);
            ronda(codigo, "a85", 4, "b85", 0);
            var antes = sala("a85", codigo);
            completar("a85", codigo, 6);
            var aMitad = sala("b85", codigo);
            cierto(!aMitad.terminada(), "terminó a mitad de la ronda");
            iguales(antes.dados(), aMitad.dados());
            jugar("b85", codigo);
            var fin = sala("b85", codigo);
            cierto(fin.terminada(), "no terminó al llegar a la meta");
            iguales(List.of("a85"), fin.ganadores());
            iguales(4, fin.ronda());
        });

        caso("Sin llegar a la meta la partida sigue", () -> {
            String codigo = enJuego("a86", 2);
            ronda(codigo, "a86", 1, "b86", 0);
            ronda(codigo, "a86", 3, "b86", 0);
            var vista = sala("a86", codigo);
            cierto(!vista.terminada(), "terminó con 15 puntos");
            iguales(3, vista.ronda());
        });

        caso("Si dos llegan en la misma ronda gana quien hizo más", () -> {
            String codigo = enJuego("a87", 2);
            ronda(codigo, "a87", 1, "b87", 1);
            ronda(codigo, "a87", 3, "b87", 3);
            ronda(codigo, "a87", 4, "b87", 4);
            ronda(codigo, "a87", 6, "b87", 9);
            iguales(List.of("b87"), sala("a87", codigo).ganadores());
        });

        caso("Si llegan con los mismos puntos, los dos ganan", () -> {
            String codigo = enJuego("a88", 2);
            ronda(codigo, "a88", 1, "b88", 1);
            ronda(codigo, "a88", 3, "b88", 3);
            ronda(codigo, "a88", 4, "b88", 4);
            ronda(codigo, "a88", 6, "b88", 8);
            var fin = sala("a88", codigo);
            cierto(fin.terminada(), "no terminó");
            iguales(List.of("a88", "b88"), fin.ganadores());
        });

        caso("Terminada la partida ya no se lanzan dados ni se juegan turnos", () -> {
            String codigo = enJuego("a89", 2);
            ronda(codigo, "a89", 1, "b89", 0);
            ronda(codigo, "a89", 3, "b89", 0);
            ronda(codigo, "a89", 4, "b89", 0);
            ronda(codigo, "a89", 6, "b89", 0);
            var fin = sala("a89", codigo);
            iguales("La partida terminó.", SalasMultijugador.terminarTurno("b89", codigo, 4, false, 9).mensaje());
            var despues = sala("a89", codigo);
            iguales(fin.ronda(), despues.ronda());
            iguales(fin.dados(), despues.dados());
            iguales(fin.zonas(), despues.zonas());
        });

        caso("Si todos llenan su tablero sin llegar, gana quien tenga más", () -> {
            String codigo = enJuego("a90", 2);
            SalasMultijugador.terminarTurno("a90", codigo, 1, true, 1);
            SalasMultijugador.terminarTurno("b90", codigo, 1, true, 3);
            var fin = sala("a90", codigo);
            cierto(fin.terminada(), "no terminó con todos los tableros llenos");
            iguales(List.of("a90"), fin.ganadores());
        });

        caso("Una zona que el mapa no tiene se rechaza", () -> {
            String codigo = enJuego("a91", 2);
            iguales("Esa zona no existe.", SalasMultijugador.terminarTurno("a91", codigo, 1, false, 10).mensaje());
            cierto(SalasMultijugador.terminarTurno("a91", codigo, 1, false, 9).exito(), "rechazó la zona 9");
        });

        caso("Si quien llegó a la meta sale, igual cuenta al terminar la ronda", () -> {
            String codigo = enJuegoDeTres("a92", "b92", "c92");
            for (int zona : List.of(1, 3, 4)) {
                completar("b92", codigo, zona);
                jugar("a92", codigo);
                jugar("c92", codigo);
            }
            completar("b92", codigo, 6);
            SalasMultijugador.salir("b92", codigo);
            jugar("a92", codigo);
            jugar("c92", codigo);
            var fin = sala("a92", codigo);
            cierto(fin.terminada(), "no terminó");
            iguales(List.of("b92"), fin.ganadores());
        });

        for (int cantidad = 2; cantidad <= 6; cantidad++) {
            final int n = cantidad;
            final String prefijo = "p" + n;
            caso("Partida de " + n + " jugadores: meta, final, ganador y mismo resultado para todos", () -> {
                String codigo = partidaDe(n, prefijo);
                int meta = Map.of(2, 26, 3, 24, 4, 22, 5, 20, 6, 20).get(n);
                int fin = meta > 22 ? 4 : 3;

                var vista = sala(prefijo + "j1", codigo);
                iguales(meta, vista.meta());
                cierto(vista.terminada(), "no terminó al llegar j1 a la meta");
                iguales(fin, vista.ronda());
                iguales(List.of(prefijo + "j1"), vista.ganadores());

                // Cada jugador recibe exactamente el mismo resultado final.
                for (int i = 2; i <= n; i++) {
                    var otra = sala(prefijo + "j" + i, codigo);
                    iguales(vista.terminada(), otra.terminada());
                    iguales(vista.ganadores(), otra.ganadores());
                    iguales(vista.zonas(), otra.zonas());
                    iguales(vista.meta(), otra.meta());
                    iguales(vista.jugadores(), otra.jugadores());
                }

                // Los puntos que el servidor usó, de mayor a menor como en la app.
                var puntos = Puntuacion.puntos(1, vista.zonas());
                iguales(fin == 4 ? 28 : 22, puntos.get(prefijo + "j1"));
                iguales(6, puntos.get(prefijo + "j2"));
                if (n >= 3) {
                    iguales(4, puntos.get(prefijo + "j3"));
                }
            });
        }

        conReloj("En una partida en juego, quien deja de consultar 1 min la abandona", () -> {
            String codigo = enJuegoDeTres("d1", "e1", "f1");
            aLos(45);
            sala("d1", codigo);
            sala("e1", codigo);
            aLos(65);
            iguales(List.of("d1", "e1"), sala("d1", codigo).jugadores());
            cierto(!SalasMultijugador.consultar("f1", codigo).exito(), "f1 siguió en la partida");
        });

        conReloj("Con menos de 1 min sin consultar todavía no es abandono", () -> {
            String codigo = enJuego("d4", 2);
            aLos(59);
            iguales(List.of("d4", "b4"), sala("d4", codigo).jugadores());
        });

        conReloj("Salir de la app medio minuto (contestar un mensaje) no es abandono", () -> {
            String codigo = enJuegoDeTres("d6", "e6", "f6");
            aLos(30);
            sala("d6", codigo);
            sala("e6", codigo);
            iguales(List.of("d6", "e6", "f6"), sala("d6", codigo).jugadores());
            cierto(SalasMultijugador.consultar("f6", codigo).exito(), "f6 no pudo volver a la partida");
        });

        conReloj("Quien vuelve antes del minuto tiene otro minuto completo", () -> {
            String codigo = enJuegoDeTres("g9", "h9", "i9");
            for (long segundo : new long[] {30, 50, 75, 100}) {
                aLos(segundo);
                sala("g9", codigo);
                sala("h9", codigo);
                // i9 sale de la app dos veces, menos de un minuto cada vez.
                if (segundo == 50) {
                    sala("i9", codigo);
                }
            }
            iguales(List.of("g9", "h9", "i9"), sala("g9", codigo).jugadores());
        });

        conReloj("La ronda ya no espera a quien perdió la conexión", () -> {
            String codigo = enJuegoDeTres("d2", "e2", "f2");
            jugar("d2", codigo);
            jugar("e2", codigo);
            iguales(1, sala("d2", codigo).ronda());
            aLos(45);
            sala("d2", codigo);
            sala("e2", codigo);
            aLos(65);
            iguales(2, sala("d2", codigo).ronda());
        });

        conReloj("Quien abandona por desconexión conserva su lugar en la zona", () -> {
            String codigo = enJuegoDeTres("d3", "e3", "f3");
            completar("f3", codigo, 1);
            aLos(45);
            sala("d3", codigo);
            sala("e3", codigo);
            aLos(65);
            var vista = sala("d3", codigo);
            cierto(!vista.jugadores().contains("f3"), "f3 siguió en la partida");
            iguales(Map.of("f3", 1), vista.zonas().get(1));
        });

        conReloj("En la sala de espera 1 min sin consultar no sacan a nadie", () -> {
            String codigo = crear("d5", 2);
            SalasMultijugador.unirse("e5", codigo);
            aLos(90);
            iguales(List.of("d5", "e5"), sala("d5", codigo).jugadores());
        });

        conReloj("Una partida terminada no saca a nadie por no consultar", () -> {
            String codigo = partidaDe(2, "q");
            aLos(90);
            var vista = sala("qj2", codigo);
            iguales(List.of("qj1", "qj2"), vista.jugadores());
            iguales(List.of("qj1"), vista.ganadores());
        });

        caso("Cerrar sesión en plena partida cuenta como abandono", () -> {
            String codigo = enJuegoDeTres("d7", "e7", "f7");
            SalasMultijugador.abandonar("f7");
            iguales(List.of("d7", "e7"), sala("d7", codigo).jugadores());
            cierto(!SalasMultijugador.consultar("f7", codigo).exito(), "f7 siguió en la partida");
        });

        caso("Si el anfitrión cierra sesión antes de comenzar, la sala se cierra", () -> {
            String codigo = crear("d8", 2);
            SalasMultijugador.unirse("e8", codigo);
            SalasMultijugador.abandonar("d8");
            cierto(!SalasMultijugador.consultar("e8", codigo).exito(), "la sala siguió abierta");
        });

        caso("Cerrar sesión sin estar en ninguna sala no falla", () -> SalasMultijugador.abandonar("nadie9"));

        caso("Si en la partida solo queda uno, gana por abandono", () -> {
            String codigo = enJuegoDeTres("h1", "i1", "k1");
            SalasMultijugador.salir("i1", codigo);
            cierto(!sala("h1", codigo).terminada(), "terminó quedando dos");
            SalasMultijugador.salir("k1", codigo);
            var vista = sala("h1", codigo);
            cierto(vista.terminada(), "no terminó al quedar uno");
            cierto(vista.porAbandono(), "no dice que fue por abandono");
            iguales(List.of("h1"), vista.ganadores());
        });

        caso("Quien se queda gana aunque el que se fue tuviera más puntos", () -> {
            String codigo = enJuegoDeTres("h2", "i2", "k2");
            completar("i2", codigo, 1);
            SalasMultijugador.salir("i2", codigo);
            SalasMultijugador.salir("k2", codigo);
            var vista = sala("h2", codigo);
            iguales(List.of("h2"), vista.ganadores());
            iguales(Map.of("i2", 1), vista.zonas().get(1));
        });

        caso("También gana si los demás se van antes de los dados", () -> {
            String codigo = comenzada("h3", 2);
            SalasMultijugador.salir("b3", codigo);
            var vista = sala("h3", codigo);
            iguales(0, vista.ronda());
            cierto(vista.terminada() && vista.porAbandono(), "no ganó por abandono");
            iguales(List.of("h3"), vista.ganadores());
        });

        caso("En la sala de espera quedarse solo no gana nada", () -> {
            String codigo = crear("h4", 3);
            SalasMultijugador.unirse("i4", codigo);
            SalasMultijugador.salir("i4", codigo);
            var vista = sala("h4", codigo);
            cierto(!vista.terminada() && !vista.porAbandono(), "terminó sin comenzar");
        });

        caso("Una partida que termina por la meta no es por abandono", () -> {
            var vista = sala("pa2j1", partidaDe(2, "pa2"));
            cierto(vista.terminada() && !vista.porAbandono(), "dice que fue por abandono");
        });

        caso("Ganar por abandono no deja jugar más rondas", () -> {
            String codigo = enJuego("h5", 2);
            SalasMultijugador.salir("b5", codigo);
            var resultado = SalasMultijugador.terminarTurno("h5", codigo, 1, false);
            iguales("La partida terminó.", resultado.mensaje());
            iguales(1, resultado.sala().ronda());
        });

        conReloj("Quien queda cuando los demás pierden la conexión gana por abandono", () -> {
            String codigo = enJuegoDeTres("h6", "i6", "k6");
            aLos(45);
            sala("h6", codigo);
            aLos(65);
            var vista = sala("h6", codigo);
            iguales(List.of("h6"), vista.jugadores());
            cierto(vista.terminada() && vista.porAbandono(), "no ganó por abandono");
        });

        conReloj("A quien sacan por no consultar se le dice que fue por inactividad", () -> {
            String codigo = enJuegoDeTres("m1", "n1", "o1");
            dejaDeConsultar(codigo, "m1", "n1");
            iguales("Te sacaron por inactividad.", mensajeAl("o1", codigo));
        });

        conReloj("El aviso de inactividad se da una sola vez", () -> {
            String codigo = enJuegoDeTres("m2", "n2", "o2");
            dejaDeConsultar(codigo, "m2", "n2");
            mensajeAl("o2", codigo);
            iguales("Esta partida ya no está disponible.", mensajeAl("o2", codigo));
        });

        conReloj("Volver a unirse tras la inactividad también lo explica", () -> {
            String codigo = enJuegoDeTres("m3", "n3", "o3");
            dejaDeConsultar(codigo, "m3", "n3");
            iguales(SalasMultijugador.MENSAJE_INACTIVIDAD, SalasMultijugador.unirse("o3", codigo).mensaje());
        });

        conReloj("Si la sala ya no existe, igual se dice que fue por inactividad", () -> {
            String codigo = enJuego("m4", 2);
            aLos(65);
            SalasMultijugador.quitarAusentes(SalasMultijugador.reloj.getAsLong());
            iguales(SalasMultijugador.MENSAJE_INACTIVIDAD, mensajeAl("m4", codigo));
        });

        caso("Quien sale por su cuenta no recibe el aviso de inactividad", () -> {
            String codigo = enJuegoDeTres("m5", "n5", "o5");
            SalasMultijugador.salir("o5", codigo);
            iguales("Esta partida ya no está disponible.", mensajeAl("o5", codigo));
        });

        conSesiones("En la sala de espera sale quien perdió su sesión", () -> {
            String codigo = crear("q1", 3);
            SalasMultijugador.unirse("q2", codigo);
            SalasMultijugador.unirse("q3", codigo);
            pierdenSesion(Set.of("q2"));
            iguales(List.of("q1", "q3"), sala("q1", codigo).jugadores());
            iguales(SalasMultijugador.MENSAJE_INACTIVIDAD, mensajeAl("q2", codigo));
        });

        conSesiones("Ya sin quien perdió su sesión, los demás pueden comenzar", () -> {
            String codigo = crear("q4", 3);
            SalasMultijugador.unirse("q5", codigo);
            SalasMultijugador.unirse("q6", codigo);
            SalasMultijugador.marcarListo("q4", codigo, true);
            SalasMultijugador.marcarListo("q5", codigo, true);
            cierto(!sala("q4", codigo).comenzada(), "comenzó sin q6");
            pierdenSesion(Set.of("q6"));
            cierto(sala("q4", codigo).comenzada(), "siguió esperando a q6");
        });

        conSesiones("Si el anfitrión pierde su sesión en la sala de espera, se cierra", () -> {
            String codigo = crear("q7", 2);
            SalasMultijugador.unirse("q8", codigo);
            pierdenSesion(Set.of("q7"));
            cierto(!SalasMultijugador.consultar("q8", codigo).exito(), "la sala siguió abierta");
        });

        conSesiones("En una partida en juego perder la sesión no saca a quien sigue consultando", () -> {
            String codigo = enJuego("q9", 2);
            pierdenSesion(Set.of("q9", "b9"));
            iguales(List.of("q9", "b9"), sala("q9", codigo).jugadores());
        });

        // Esta va al final: deja vacías todas las salas de las pruebas anteriores.
        caso("Tras 5 minutos sin consultar el anfitrión pierde la sala", () -> {
            String codigo = crear("a18", 2);
            SalasMultijugador.unirse("b18", codigo);
            SalasMultijugador.quitarAusentes(System.currentTimeMillis() + TRAS_AUSENCIA);
            cierto(!SalasMultijugador.consultar("b18", codigo).exito(), "la sala siguió abierta");
        });
        caso("Al terminar, la sala trae el último tablero de cada jugador", () -> {
            String codigo = enJuego("t1", 2);
            String deT1 = "1" + "0".repeat(48);
            String deB1 = "2" + "0".repeat(48);
            SalasMultijugador.terminarTurno("t1", codigo, 1, true, null, deT1);
            SalasMultijugador.terminarTurno("b1", codigo, 1, true, null, deB1);
            var vista = sala("t1", codigo);
            cierto(vista.terminada(), "no terminó");
            iguales(Map.of("t1", deT1, "b1", deB1), vista.tablerosFinales());
            iguales(List.of("t1", "b1"), List.copyOf(vista.tablerosFinales().keySet()));
        });

        caso("Mientras se juega no se ve el tablero de nadie", () -> {
            String codigo = enJuego("t2", 2);
            SalasMultijugador.terminarTurno("t2", codigo, 1, false, null, "1" + "0".repeat(48));
            iguales(Map.of(), sala("b2", codigo).tablerosFinales());
            iguales(Map.of(), sala("t2", codigo).tablerosFinales());
        });

        caso("Cuenta el tablero del último turno, no uno anterior", () -> {
            String codigo = enJuego("t3", 2);
            SalasMultijugador.terminarTurno("t3", codigo, 1, false, null, "1" + "0".repeat(48));
            SalasMultijugador.terminarTurno("b3", codigo, 1, false, null, "2" + "0".repeat(48));
            SalasMultijugador.terminarTurno("t3", codigo, 2, true, null, "11" + "0".repeat(47));
            SalasMultijugador.terminarTurno("b3", codigo, 2, true, null, "22" + "0".repeat(47));
            iguales("11" + "0".repeat(47), sala("t3", codigo).tablerosFinales().get("t3"));
        });

        caso("Quien no jugó ningún turno muestra el tablero con el que empezó", () -> {
            String codigo = comenzada("t4", 2);
            String inicial = "1234560" + "0".repeat(42);
            SalasMultijugador.finalizarTablero("t4", codigo, ORDEN, inicial);
            SalasMultijugador.finalizarTablero("b4", codigo, OTRO_ORDEN, "6543210" + "0".repeat(42));
            // b4 se va antes de jugar: t4 gana por abandono.
            SalasMultijugador.salir("b4", codigo);
            var vista = sala("t4", codigo);
            cierto(vista.terminada() && vista.porAbandono(), "no terminó por abandono");
            iguales(inicial, vista.tablerosFinales().get("t4"));
        });

        caso("También aparece el tablero de quien abandonó", () -> {
            String codigo = enJuegoDeTres("t5", "u5", "v5");
            String deV5 = "5" + "0".repeat(48);
            SalasMultijugador.terminarTurno("v5", codigo, 1, false, null, deV5);
            SalasMultijugador.salir("v5", codigo);
            SalasMultijugador.terminarTurno("t5", codigo, 1, true, null, "1".repeat(49));
            SalasMultijugador.terminarTurno("u5", codigo, 1, true, null, "2".repeat(49));
            var vista = sala("t5", codigo);
            cierto(vista.terminada(), "no terminó");
            cierto(!vista.jugadores().contains("v5"), "v5 sigue en la partida");
            iguales(deV5, vista.tablerosFinales().get("v5"));
            iguales(List.of("t5", "u5", "v5"), List.copyOf(vista.tablerosFinales().keySet()));
        });

        caso("Un tablero mal formado se ignora sin frenar el turno", () -> {
            String codigo = enJuego("t6", 2);
            var resultado = SalasMultijugador.terminarTurno("t6", codigo, 1, true, null, "basura");
            cierto(resultado.exito(), "rechazó el turno");
            cierto(resultado.sala().jugaron().contains("t6"), "no contó el turno");
            SalasMultijugador.terminarTurno("b6", codigo, 1, true, null, "2".repeat(49));
            var vista = sala("t6", codigo);
            cierto(!vista.tablerosFinales().containsKey("t6"), "guardó un tablero mal formado");
            iguales("2".repeat(49), vista.tablerosFinales().get("b6"));
        });

        caso("Un turno sin tablero (app vieja) sigue funcionando", () -> {
            String codigo = enJuego("t7", 2);
            SalasMultijugador.terminarTurno("t7", codigo, 1, true, null);
            SalasMultijugador.terminarTurno("b7", codigo, 1, true, null);
            var vista = sala("t7", codigo);
            cierto(vista.terminada(), "no terminó");
            iguales(Map.of(), vista.tablerosFinales());
        });

        caso("Antes de comenzar no se ve el tablero de nadie", () -> {
            String codigo = comenzada("w91", 2);
            SalasMultijugador.finalizarTablero("w91", codigo, ORDEN, "1234560" + "0".repeat(42));
            iguales(Map.of(), sala("b91", codigo).tablerosEnJuego());
        });

        caso("En la ronda 1 se ven los tableros iniciales de los demás, no el propio", () -> {
            String codigo = comenzada("w97", 2);
            String deW2 = "1234560" + "0".repeat(42);
            String deB2 = "6543210" + "0".repeat(42);
            SalasMultijugador.finalizarTablero("w97", codigo, ORDEN, deW2);
            SalasMultijugador.finalizarTablero("b97", codigo, OTRO_ORDEN, deB2);
            iguales(1, sala("w97", codigo).ronda());
            iguales(Map.of("b97", deB2), sala("w97", codigo).tablerosEnJuego());
            iguales(Map.of("w97", deW2), sala("b97", codigo).tablerosEnJuego());
        });

        caso("Lo que alguien mueve en la ronda en curso no se ve hasta cerrarla", () -> {
            String codigo = comenzada("w93", 2);
            String inicialW3 = "1234560" + "0".repeat(42);
            SalasMultijugador.finalizarTablero("w93", codigo, ORDEN, inicialW3);
            SalasMultijugador.finalizarTablero("b93", codigo, OTRO_ORDEN, "6543210" + "0".repeat(42));
            String movioW3 = "1234561" + "0".repeat(42);
            SalasMultijugador.terminarTurno("w93", codigo, 1, false, null, movioW3);
            // b3 aún no juega la ronda 1: sigue viendo el tablero de w3 como empezó.
            iguales(inicialW3, sala("b93", codigo).tablerosEnJuego().get("w93"));

            SalasMultijugador.terminarTurno("b93", codigo, 1, false, null, "6543212" + "0".repeat(42));
            // Ya se cerró la ronda 1 y se lanzó la 2: ahora sí se ve.
            iguales(2, sala("b93", codigo).ronda());
            iguales(movioW3, sala("b93", codigo).tablerosEnJuego().get("w93"));
        });

        caso("Con tres jugadores cada uno ve a los otros dos, en orden", () -> {
            String codigo = enJuegoDeTres("w94", "x94", "y94");
            SalasMultijugador.terminarTurno("w94", codigo, 1, false, null, "1".repeat(48) + "0");
            SalasMultijugador.terminarTurno("x94", codigo, 1, false, null, "2".repeat(48) + "0");
            SalasMultijugador.terminarTurno("y94", codigo, 1, false, null, "3".repeat(48) + "0");
            var deX4 = sala("x94", codigo).tablerosEnJuego();
            iguales(List.of("w94", "y94"), List.copyOf(deX4.keySet()));
            iguales("1".repeat(48) + "0", deX4.get("w94"));
            iguales("3".repeat(48) + "0", deX4.get("y94"));
        });

        caso("Al terminar ya no van los tableros en juego, sino los finales", () -> {
            String codigo = enJuego("w95", 2);
            SalasMultijugador.terminarTurno("w95", codigo, 1, true, null, "1".repeat(49));
            SalasMultijugador.terminarTurno("b95", codigo, 1, true, null, "2".repeat(49));
            var vista = sala("w95", codigo);
            cierto(vista.terminada(), "no terminó");
            iguales(Map.of(), vista.tablerosEnJuego());
            iguales("2".repeat(49), vista.tablerosFinales().get("b95"));
        });
    }
}
