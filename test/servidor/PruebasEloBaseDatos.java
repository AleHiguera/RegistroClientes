package servidor;

import static servidor.Pruebas.caso;
import static servidor.Pruebas.cierto;
import static servidor.Pruebas.iguales;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * El ELO guardado en una base de datos SQLite de verdad, en un archivo temporal que se borra al terminar. No toca
 * clientes.db.
 */
final class PruebasEloBaseDatos {
    private PruebasEloBaseDatos() {}

    @FunctionalInterface
    private interface ConBase {
        void probar(EloEnBaseDatos.Conexiones conexiones) throws Exception;
    }

    /** Una base de datos nueva con la tabla de clientes como la creaba el servidor antes del ELO. */
    private static void conBaseVieja(String nombre, ConBase prueba) {
        caso(nombre, () -> {
            Path archivo = Files.createTempFile("brilliant-elo-", ".db");
            String url = "jdbc:sqlite:" + archivo;
            EloEnBaseDatos.Conexiones conexiones = () -> DriverManager.getConnection(url);
            try {
                try (Connection c = conexiones.abrir(); Statement s = c.createStatement()) {
                    s.execute("CREATE TABLE clientes (id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + "usuario TEXT NOT NULL UNIQUE COLLATE NOCASE, nombre TEXT NOT NULL,"
                            + "correo TEXT NOT NULL UNIQUE COLLATE NOCASE, password_hash TEXT NOT NULL,"
                            + "fecha_registro TEXT NOT NULL DEFAULT (datetime('now', 'localtime')))");
                }
                prueba.probar(conexiones);
            } finally {
                Files.deleteIfExists(archivo);
            }
        });
    }

    private static void cuenta(EloEnBaseDatos.Conexiones conexiones, String usuario) throws SQLException {
        try (Connection c = conexiones.abrir();
             PreparedStatement p = c.prepareStatement(
                     "INSERT INTO clientes (usuario, nombre, correo, password_hash) VALUES (?, ?, ?, 'x')")) {
            p.setString(1, usuario);
            p.setString(2, usuario);
            p.setString(3, usuario + "@correo.com");
            p.executeUpdate();
        }
    }

    /** Como quedaba la base con el ELO inicial de antes: la columna con 1000 y estas cuentas en 1000. */
    private static void conColumnaDe1000(EloEnBaseDatos.Conexiones conexiones, String... usuarios)
            throws SQLException {
        try (Connection c = conexiones.abrir(); Statement s = c.createStatement()) {
            s.execute("ALTER TABLE clientes ADD COLUMN elo INTEGER NOT NULL DEFAULT 1000");
        }
        for (String usuario : usuarios) {
            cuenta(conexiones, usuario);
        }
    }

    private static void preparar(EloEnBaseDatos.Conexiones conexiones) throws SQLException {
        try (Connection c = conexiones.abrir()) {
            EloEnBaseDatos.prepararEsquema(c);
        }
    }

    /** Las filas del historial como texto: "usuario sala lugar antes cambio despues". */
    private static List<String> historial(EloEnBaseDatos.Conexiones conexiones) throws SQLException {
        List<String> filas = new ArrayList<>();
        try (Connection c = conexiones.abrir(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT * FROM historial_elo ORDER BY id")) {
            while (r.next()) {
                filas.add(r.getString("usuario") + " " + r.getString("sala") + " " + r.getInt("lugar") + " "
                        + r.getInt("antes") + " " + r.getInt("cambio") + " " + r.getInt("despues")
                        + (r.getString("fecha").isBlank() ? " sin fecha" : ""));
            }
        }
        return filas;
    }

    static void ejecutar() {
        conBaseVieja("BD: las cuentas que ya existían empiezan con 0 de ELO", conexiones -> {
            cuenta(conexiones, "ana");
            preparar(conexiones);
            iguales(0, new EloEnBaseDatos(conexiones).eloDe("ana"));
        });

        conBaseVieja("BD: una cuenta nueva también empieza con 0", conexiones -> {
            preparar(conexiones);
            cuenta(conexiones, "luis");
            iguales(0, new EloEnBaseDatos(conexiones).eloDe("luis"));
        });

        conBaseVieja("BD: una base preparada con 1000 y sin partidas pasa a 0", conexiones -> {
            conColumnaDe1000(conexiones, "ana", "luis");
            preparar(conexiones);
            var elo = new EloEnBaseDatos(conexiones);
            iguales(0, elo.eloDe("ana"));
            iguales(0, elo.eloDe("luis"));
        });

        conBaseVieja("BD: si ya se jugó con ELO, preparar no le quita nada a nadie", conexiones -> {
            conColumnaDe1000(conexiones, "ana", "luis");
            preparar(conexiones);
            var elo = new EloEnBaseDatos(conexiones);
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 0, 16), ResultadoElo.de("luis", 2, 0, 0)));
            preparar(conexiones);
            iguales(16, elo.eloDe("ana"));
            iguales(0, elo.eloDe("luis"));
        });

        conBaseVieja("BD: reiniciar a 0 sin partidas se puede hacer varias veces", conexiones -> {
            conColumnaDe1000(conexiones, "ana");
            preparar(conexiones);
            preparar(conexiones);
            iguales(0, new EloEnBaseDatos(conexiones).eloDe("ana"));
            iguales(List.of(), historial(conexiones));
        });

        conBaseVieja("BD: preparar la base dos veces no rompe nada ni reinicia el ELO", conexiones -> {
            cuenta(conexiones, "ana");
            preparar(conexiones);
            var elo = new EloEnBaseDatos(conexiones);
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 1000, 16)));
            preparar(conexiones);
            iguales(1016, elo.eloDe("ana"));
        });

        conBaseVieja("BD: un usuario que no existe tiene el ELO inicial", conexiones -> {
            preparar(conexiones);
            iguales(Elo.INICIAL, new EloEnBaseDatos(conexiones).eloDe("nadie"));
        });

        conBaseVieja("BD: guardar deja el ELO nuevo de cada jugador", conexiones -> {
            cuenta(conexiones, "ana");
            cuenta(conexiones, "luis");
            preparar(conexiones);
            var elo = new EloEnBaseDatos(conexiones);
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 1000, 16), ResultadoElo.de("luis", 2, 1000, -16)));
            iguales(1016, elo.eloDe("ana"));
            iguales(984, elo.eloDe("luis"));
        });

        conBaseVieja("BD: el ELO se conserva para la siguiente partida", conexiones -> {
            cuenta(conexiones, "ana");
            preparar(conexiones);
            new EloEnBaseDatos(conexiones).guardar("P1", List.of(ResultadoElo.de("ana", 1, 1000, 16)));
            // Otro objeto, como al reiniciar el servidor.
            var otro = new EloEnBaseDatos(conexiones);
            iguales(1016, otro.eloDe("ana"));
            otro.guardar("P2", List.of(ResultadoElo.de("ana", 1, 1016, 15)));
            iguales(1031, new EloEnBaseDatos(conexiones).eloDe("ana"));
        });

        conBaseVieja("BD: cada partida queda en el historial de cada jugador", conexiones -> {
            cuenta(conexiones, "ana");
            cuenta(conexiones, "luis");
            preparar(conexiones);
            new EloEnBaseDatos(conexiones).guardar("ABC234",
                    List.of(ResultadoElo.de("ana", 1, 1000, 16), ResultadoElo.de("luis", 2, 1000, -16)));
            iguales(List.of("ana ABC234 1 1000 16 1016", "luis ABC234 2 1000 -16 984"), historial(conexiones));
        });

        conBaseVieja("BD: el usuario se encuentra sin importar mayúsculas", conexiones -> {
            cuenta(conexiones, "Ana");
            preparar(conexiones);
            var elo = new EloEnBaseDatos(conexiones);
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 1000, 16)));
            iguales(1016, elo.eloDe("ANA"));
        });

        conBaseVieja("BD: si algo falla al guardar, no queda nada a medias", conexiones -> {
            cuenta(conexiones, "ana");
            cuenta(conexiones, "luis");
            preparar(conexiones);
            // Sin la tabla del historial, guardar falla después de cambiar el ELO de ana.
            try (Connection c = conexiones.abrir(); Statement s = c.createStatement()) {
                s.execute("DROP TABLE historial_elo");
            }
            var elo = new EloEnBaseDatos(conexiones);
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 0, 16), ResultadoElo.de("luis", 2, 0, 0)));
            iguales(0, elo.eloDe("ana"));
            iguales(0, elo.eloDe("luis"));
        });

        caso("BD: sin conexión, el ELO que se lee es el inicial y guardar no rompe nada", () -> {
            var elo = new EloEnBaseDatos(() -> {
                throw new SQLException("sin base de datos");
            });
            iguales(Elo.INICIAL, elo.eloDe("ana"));
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 0, 16)));
            cierto(true, "");
        });

        caso("Memoria: empieza con 0, guarda y no distingue mayúsculas", () -> {
            var elo = new EloEnMemoria();
            iguales(0, elo.eloDe("ana"));
            elo.guardar("ABC234", List.of(ResultadoElo.de("Ana", 1, 0, 16)));
            iguales(16, elo.eloDe("ana"));
            iguales(List.of("ABC234"), elo.salasGuardadas());
            iguales(1, elo.historial().size());
        });

        conBaseVieja("BD: el Salón lee el ELO de todos los registrados, aunque no hayan jugado", conexiones -> {
            cuenta(conexiones, "Ana");
            cuenta(conexiones, "luis");
            preparar(conexiones);
            var elo = new EloEnBaseDatos(conexiones);
            elo.guardar("ABC234", List.of(ResultadoElo.de("ana", 1, 0, 16)));
            iguales(java.util.Map.of("Ana", 16, "luis", 0), elo.todos());
        });

        conBaseVieja("BD: sin cuentas el Salón está vacío", conexiones -> {
            preparar(conexiones);
            iguales(java.util.Map.of(), new EloEnBaseDatos(conexiones).todos());
        });

        caso("BD: sin conexión el Salón queda vacío y no rompe nada", () -> iguales(java.util.Map.of(),
                new EloEnBaseDatos(() -> {
                    throw new SQLException("sin base de datos");
                }).todos()));

        caso("Memoria: el Salón tiene a quienes ya tienen ELO, escritos como llegaron", () -> {
            var elo = new EloEnMemoria();
            elo.poner("Ana", 5);
            elo.guardar("P1", List.of(ResultadoElo.de("luis", 1, 0, 16), ResultadoElo.de("ana", 2, 5, -5)));
            iguales(java.util.Map.of("Ana", 0, "luis", 16), elo.todos());
        });

        caso("Memoria: para las pruebas se puede empezar con otro ELO", () -> {
            var elo = new EloEnMemoria(1000);
            iguales(1000, elo.eloDe("ana"));
            elo.poner("luis", 3);
            iguales(3, elo.eloDe("luis"));
        });
    }
}
