package servidor;

import static servidor.Pruebas.caso;
import static servidor.Pruebas.cierto;
import static servidor.Pruebas.iguales;

import java.util.List;
import java.util.Map;

/** El ELO dentro de las salas: se ve en la sala de espera, no cambia al jugar y se calcula una vez al terminar. */
final class PruebasEloEnSalas {
    private static final String ORDEN = "1,2,3,4,5,6";
    /** La zona amarilla del Mapa 1: el primero en llenarla gana 8 puntos. */
    private static final int AMARILLA = 1;

    /** Las pruebas de la fórmula usan jugadores que ya llevan ELO, lejos del piso de 0. */
    private static final int VETERANO = 1000;

    private static EloEnMemoria elo;

    private PruebasEloEnSalas() {}

    @FunctionalInterface
    private interface Prueba {
        void probar() throws Exception;
    }

    /** Cada prueba con su propio ELO en memoria (todos con [VETERANO]), y al terminar se deja como estaba. */
    private static void conElo(String nombre, Prueba prueba) {
        conElo(nombre, new EloEnMemoria(VETERANO), prueba);
    }

    /** Igual, pero con jugadores nuevos que empiezan con el ELO inicial (0). */
    private static void conNuevos(String nombre, Prueba prueba) {
        conElo(nombre, new EloEnMemoria(), prueba);
    }

    private static void conElo(String nombre, EloEnMemoria repositorio, Prueba prueba) {
        caso(nombre, () -> {
            RepositorioElo anterior = RepositorioElo.Actual.repositorio;
            elo = repositorio;
            RepositorioElo.Actual.repositorio = elo;
            try {
                prueba.probar();
            } finally {
                RepositorioElo.Actual.repositorio = anterior;
            }
        });
    }

    private static SalasMultijugador.Vista sala(String usuario, String codigo) {
        return SalasMultijugador.consultar(usuario, codigo).sala();
    }

    /** Sala del Mapa 1 con estos jugadores, todos listos y con su tablero: ya va en la ronda 1. */
    private static String enJuego(String... jugadores) {
        String codigo = SalasMultijugador.crear(jugadores[0], 1, jugadores.length).sala().codigo();
        for (String jugador : List.of(jugadores).subList(1, jugadores.length)) {
            SalasMultijugador.unirse(jugador, codigo);
        }
        for (String jugador : jugadores) {
            SalasMultijugador.marcarListo(jugador, codigo, true);
        }
        for (String jugador : jugadores) {
            SalasMultijugador.finalizarTablero(jugador, codigo, ORDEN);
        }
        return codigo;
    }

    /** Todos llenan su tablero en la ronda actual; [ganador] además llena la zona amarilla. Así termina. */
    private static void terminarCon(String codigo, String ganador, String... demas) {
        int ronda = sala(ganador, codigo).ronda();
        SalasMultijugador.terminarTurno(ganador, codigo, ronda, true, AMARILLA);
        for (String jugador : demas) {
            SalasMultijugador.terminarTurno(jugador, codigo, ronda, true, null);
        }
    }

    static void ejecutar() {
        conNuevos("ELO en sala: los jugadores nuevos se ven con 0", () -> {
            String codigo = SalasMultijugador.crear("na1", 1, 2).sala().codigo();
            SalasMultijugador.unirse("na2", codigo);
            iguales(Map.of("na1", 0, "na2", 0), sala("na1", codigo).elos());
        });

        conNuevos("ELO en sala: entre nuevos, quien gana sube 16 y quien pierde se queda en 0", () -> {
            String codigo = enJuego("nb1", "nb2");
            terminarCon(codigo, "nb1", "nb2");
            var resultados = sala("nb1", codigo).resultadosElo();
            iguales(ResultadoElo.de("nb1", 1, 0, 16), resultados.get("nb1"));
            iguales(ResultadoElo.de("nb2", 2, 0, 0), resultados.get("nb2"));
            iguales(16, elo.eloDe("nb1"));
            iguales(0, elo.eloDe("nb2"));
        });

        conNuevos("ELO en sala: con poco ELO, al perder solo se pierde lo que se tiene", () -> {
            elo.poner("nc2", 5);
            String codigo = enJuego("nc1", "nc2");
            terminarCon(codigo, "nc1", "nc2");
            iguales(0, elo.eloDe("nc2"));
            iguales(-5, sala("nc1", codigo).resultadosElo().get("nc2").cambio());
        });

        conNuevos("ELO en sala: quien abandona con 0 se queda en 0", () -> {
            String codigo = enJuego("nd1", "nd2", "nd3");
            SalasMultijugador.salir("nd3", codigo);
            terminarCon(codigo, "nd1", "nd2");
            iguales(0, elo.eloDe("nd3"));
        });

        conNuevos("ELO en sala: partida tras partida el ganador sigue subiendo", () -> {
            for (int partida = 1; partida <= 3; partida++) {
                String codigo = enJuego("ne1", "ne2");
                terminarCon(codigo, "ne1", "ne2");
                SalasMultijugador.salir("ne1", codigo);
                SalasMultijugador.salir("ne2", codigo);
            }
            cierto(elo.eloDe("ne1") > 32, "ne1 quedó con " + elo.eloDe("ne1"));
            iguales(0, elo.eloDe("ne2"));
        });

        conElo("ELO en sala: la sala de espera muestra el ELO de cada jugador", () -> {
            elo.poner("ea2", 1100);
            String codigo = SalasMultijugador.crear("ea1", 1, 3).sala().codigo();
            SalasMultijugador.unirse("ea2", codigo);
            iguales(Map.of("ea1", 1000, "ea2", 1100), sala("ea1", codigo).elos());
        });

        conElo("ELO en sala: todos ven el mismo ELO de los demás", () -> {
            elo.poner("eb2", 950);
            String codigo = enJuego("eb1", "eb2");
            iguales(sala("eb1", codigo).elos(), sala("eb2", codigo).elos());
        });

        conElo("ELO en sala: mientras se juega no cambia y no hay resultados", () -> {
            String codigo = enJuego("ec1", "ec2");
            var vista = sala("ec1", codigo);
            iguales(Map.of("ec1", 1000, "ec2", 1000), vista.elos());
            iguales(Map.of(), vista.resultadosElo());
            iguales(List.of(), elo.salasGuardadas());
        });

        conElo("ELO en sala: al terminar, quien gana sube y quien pierde baja", () -> {
            String codigo = enJuego("ed1", "ed2");
            terminarCon(codigo, "ed1", "ed2");
            var vista = sala("ed1", codigo);
            cierto(vista.terminada(), "no terminó");
            iguales(ResultadoElo.de("ed1", 1, 1000, 16), vista.resultadosElo().get("ed1"));
            iguales(ResultadoElo.de("ed2", 2, 1000, -16), vista.resultadosElo().get("ed2"));
        });

        conElo("ELO en sala: el nuevo ELO queda guardado", () -> {
            String codigo = enJuego("ee1", "ee2");
            terminarCon(codigo, "ee1", "ee2");
            iguales(1016, elo.eloDe("ee1"));
            iguales(984, elo.eloDe("ee2"));
        });

        conElo("ELO en sala: la siguiente partida empieza con el ELO nuevo", () -> {
            String primera = enJuego("ef1", "ef2");
            terminarCon(primera, "ef1", "ef2");
            SalasMultijugador.salir("ef1", primera);
            SalasMultijugador.salir("ef2", primera);

            String segunda = SalasMultijugador.crear("ef1", 1, 2).sala().codigo();
            SalasMultijugador.unirse("ef2", segunda);
            iguales(Map.of("ef1", 1016, "ef2", 984), sala("ef1", segunda).elos());
        });

        conElo("ELO en sala: se calcula y se guarda una sola vez", () -> {
            String codigo = enJuego("eg1", "eg2");
            terminarCon(codigo, "eg1", "eg2");
            var primera = sala("eg1", codigo).resultadosElo();
            for (int i = 0; i < 5; i++) {
                sala("eg1", codigo);
                sala("eg2", codigo);
                SalasMultijugador.terminarTurno("eg2", codigo, sala("eg2", codigo).ronda(), true, null);
            }
            iguales(primera, sala("eg2", codigo).resultadosElo());
            iguales(List.of(codigo), elo.salasGuardadas());
            iguales(1016, elo.eloDe("eg1"));
        });

        conElo("ELO en sala: todos los jugadores ven el mismo resultado", () -> {
            String codigo = enJuego("eh1", "eh2", "eh3");
            terminarCon(codigo, "eh1", "eh2", "eh3");
            var resultados = sala("eh1", codigo).resultadosElo();
            iguales(resultados, sala("eh2", codigo).resultadosElo());
            iguales(resultados, sala("eh3", codigo).resultadosElo());
            iguales(3, resultados.size());
        });

        conElo("ELO en sala: los empatados en puntos no ganan ni pierden con el mismo ELO", () -> {
            String codigo = enJuego("ei1", "ei2");
            int ronda = sala("ei1", codigo).ronda();
            // Nadie llena ninguna zona: los dos terminan con 0 y ganan juntos.
            SalasMultijugador.terminarTurno("ei1", codigo, ronda, true, null);
            SalasMultijugador.terminarTurno("ei2", codigo, ronda, true, null);
            var vista = sala("ei1", codigo);
            iguales(List.of("ei1", "ei2"), vista.ganadores());
            iguales(0, vista.resultadosElo().get("ei1").cambio());
            iguales(0, vista.resultadosElo().get("ei2").cambio());
            iguales(1, vista.resultadosElo().get("ei2").lugar());
        });

        conElo("ELO en sala: empatar con alguien más fuerte da puntos al más débil", () -> {
            elo.poner("ej1", 1200);
            String codigo = enJuego("ej1", "ej2");
            int ronda = sala("ej1", codigo).ronda();
            SalasMultijugador.terminarTurno("ej1", codigo, ronda, true, null);
            SalasMultijugador.terminarTurno("ej2", codigo, ronda, true, null);
            var resultados = sala("ej1", codigo).resultadosElo();
            iguales(-8, resultados.get("ej1").cambio());
            iguales(8, resultados.get("ej2").cambio());
        });

        conElo("ELO en sala: ganarle al favorito da más puntos", () -> {
            elo.poner("ek2", 1200);
            String codigo = enJuego("ek1", "ek2");
            terminarCon(codigo, "ek1", "ek2");
            iguales(24, sala("ek1", codigo).resultadosElo().get("ek1").cambio());
            iguales(1176, elo.eloDe("ek2"));
        });

        conElo("ELO en sala: quien abandona queda último aunque llevara más puntos", () -> {
            String codigo = enJuego("el1", "el2", "el3");
            int ronda = sala("el1", codigo).ronda();
            // el3 llena la zona amarilla (8 puntos) y luego se va.
            SalasMultijugador.terminarTurno("el3", codigo, ronda, false, AMARILLA);
            SalasMultijugador.salir("el3", codigo);
            SalasMultijugador.terminarTurno("el1", codigo, ronda, true, null);
            SalasMultijugador.terminarTurno("el2", codigo, ronda, true, null);

            var resultados = sala("el1", codigo).resultadosElo();
            // el1 y el2 empatan en el 1.º con 0 puntos; el3, con 8, queda debajo de los dos.
            iguales(2, resultados.get("el3").lugar());
            cierto(resultados.get("el3").cambio() < 0, "quien abandonó no perdió: " + resultados);
            iguales(1, resultados.get("el1").lugar());
            iguales(1, resultados.get("el2").lugar());
        });

        conElo("ELO en sala: al ganar por abandono, quien se quedó sube y quien se fue baja", () -> {
            String codigo = enJuego("em1", "em2");
            SalasMultijugador.salir("em2", codigo);
            var vista = sala("em1", codigo);
            cierto(vista.terminada() && vista.porAbandono(), "no terminó por abandono");
            iguales(16, vista.resultadosElo().get("em1").cambio());
            iguales(-16, vista.resultadosElo().get("em2").cambio());
            iguales(984, elo.eloDe("em2"));
        });

        conElo("ELO en sala: quien se va de la sala de espera no cuenta", () -> {
            String codigo = SalasMultijugador.crear("en1", 1, 3).sala().codigo();
            SalasMultijugador.unirse("en2", codigo);
            SalasMultijugador.unirse("en3", codigo);
            SalasMultijugador.salir("en3", codigo);
            for (String jugador : List.of("en1", "en2")) {
                SalasMultijugador.marcarListo(jugador, codigo, true);
            }
            for (String jugador : List.of("en1", "en2")) {
                SalasMultijugador.finalizarTablero(jugador, codigo, ORDEN);
            }
            terminarCon(codigo, "en1", "en2");
            var resultados = sala("en1", codigo).resultadosElo();
            iguales(List.of("en1", "en2"), List.copyOf(resultados.keySet()));
            iguales(1000, elo.eloDe("en3"));
        });

        conElo("ELO en sala: el ELO de quien abandonó se sigue viendo", () -> {
            String codigo = enJuego("eo1", "eo2", "eo3");
            SalasMultijugador.salir("eo3", codigo);
            cierto(sala("eo1", codigo).elos().containsKey("eo3"), "ya no se ve el ELO de eo3");
        });

        conElo("ELO en sala: funciona con 6 jugadores", () -> {
            String codigo = enJuego("ep1", "ep2", "ep3", "ep4", "ep5", "ep6");
            terminarCon(codigo, "ep1", "ep2", "ep3", "ep4", "ep5", "ep6");
            var resultados = sala("ep1", codigo).resultadosElo();
            iguales(6, resultados.size());
            // ep1 ganó; los otros cinco empataron en 0 puntos.
            iguales(16, resultados.get("ep1").cambio());
            for (String jugador : List.of("ep2", "ep3", "ep4", "ep5", "ep6")) {
                iguales(2, resultados.get(jugador).lugar());
                iguales(-3, resultados.get(jugador).cambio());
            }
        });

        conElo("ELO en sala: si no se puede guardar, la partida termina igual y se ve el resultado", () -> {
            RepositorioElo.Actual.repositorio = new RepositorioElo() {
                @Override
                public int eloDe(String usuario) {
                    return Elo.INICIAL;
                }

                @Override
                public void guardar(String codigoSala, List<ResultadoElo> resultados) {
                    throw new IllegalStateException("sin base de datos");
                }

                @Override
                public Map<String, Integer> todos() {
                    return Map.of();
                }
            };
            String codigo = enJuego("eq1", "eq2");
            terminarCon(codigo, "eq1", "eq2");
            var vista = sala("eq1", codigo);
            cierto(vista.terminada(), "no terminó");
            iguales(16, vista.resultadosElo().get("eq1").cambio());
        });

        conElo("ELO en sala: antes + cambio = después para todos", () -> {
            elo.poner("er1", 1043);
            elo.poner("er2", 987);
            elo.poner("er3", 1120);
            String codigo = enJuego("er1", "er2", "er3");
            terminarCon(codigo, "er2", "er1", "er3");
            for (ResultadoElo r : sala("er1", codigo).resultadosElo().values()) {
                iguales(r.antes() + r.cambio(), r.despues());
                iguales(r.despues(), elo.eloDe(r.usuario()));
            }
        });
    }
}
