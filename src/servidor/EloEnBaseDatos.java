package servidor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Guarda el ELO en la base de datos: el actual en la columna [elo] de cada cuenta y cada partida en [historial_elo].
 * Un resultado se guarda entero o nada (una transacción), para que ningún jugador quede con la partida a medias.
 */
final class EloEnBaseDatos implements RepositorioElo {
    /** Abre una conexión nueva; así las pruebas pueden usar otra base de datos. */
    @FunctionalInterface
    interface Conexiones {
        Connection abrir() throws SQLException;
    }

    private final Conexiones conexiones;

    EloEnBaseDatos(Conexiones conexiones) {
        this.conexiones = conexiones;
    }

    /**
     * Agrega lo que necesita el ELO a una base de datos que ya tiene la tabla de clientes: la columna [elo] (con
     * [Elo#INICIAL] para las cuentas que ya existían) y la tabla del historial. Se puede llamar varias veces.
     */
    static void prepararEsquema(Connection conexion) throws SQLException {
        try (Statement stmt = conexion.createStatement()) {
            if (!tieneColumna(conexion, "clientes", "elo")) {
                stmt.execute("ALTER TABLE clientes ADD COLUMN elo INTEGER NOT NULL DEFAULT " + Elo.INICIAL);
            }
            stmt.execute("CREATE TABLE IF NOT EXISTS historial_elo (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "usuario TEXT NOT NULL COLLATE NOCASE," +
                    "sala TEXT NOT NULL," +
                    "lugar INTEGER NOT NULL," +
                    "antes INTEGER NOT NULL," +
                    "cambio INTEGER NOT NULL," +
                    "despues INTEGER NOT NULL," +
                    "fecha TEXT NOT NULL DEFAULT (datetime('now', 'localtime')))");
        }
        reiniciarSiNadieHaJugado(conexion);
    }

    /**
     * Mientras no se haya jugado ninguna partida con ELO, todas las cuentas tienen el ELO inicial. Así una base que se
     * preparó cuando el inicial era otro (por ejemplo 1000) pasa al inicial de ahora sin perder nada de nadie.
     */
    static void reiniciarSiNadieHaJugado(Connection conexion) throws SQLException {
        try (Statement stmt = conexion.createStatement();
             ResultSet partidas = stmt.executeQuery("SELECT COUNT(*) FROM historial_elo")) {
            if (partidas.next() && partidas.getInt(1) > 0) {
                return;
            }
        }
        try (Statement stmt = conexion.createStatement()) {
            stmt.executeUpdate("UPDATE clientes SET elo = " + Elo.INICIAL + " WHERE elo <> " + Elo.INICIAL);
        }
    }

    private static boolean tieneColumna(Connection conexion, String tabla, String columna) throws SQLException {
        try (Statement stmt = conexion.createStatement();
             ResultSet columnas = stmt.executeQuery("PRAGMA table_info(" + tabla + ")")) {
            while (columnas.next()) {
                if (columna.equalsIgnoreCase(columnas.getString("name"))) {
                    return true;
                }
            }
            return false;
        }
    }

    @Override
    public int eloDe(String usuario) {
        try (Connection conexion = conexiones.abrir();
             PreparedStatement consulta = conexion.prepareStatement("SELECT elo FROM clientes WHERE usuario = ?")) {
            consulta.setString(1, usuario);
            try (ResultSet fila = consulta.executeQuery()) {
                return fila.next() ? fila.getInt("elo") : Elo.INICIAL;
            }
        } catch (SQLException e) {
            System.err.println("[DB] Error al leer el ELO de " + usuario + ": " + e.getMessage());
            return Elo.INICIAL;
        }
    }

    @Override
    public Map<String, Integer> todos() {
        Map<String, Integer> elos = new LinkedHashMap<>();
        try (Connection conexion = conexiones.abrir();
             Statement consulta = conexion.createStatement();
             ResultSet filas = consulta.executeQuery("SELECT usuario, elo FROM clientes")) {
            while (filas.next()) {
                elos.put(filas.getString("usuario"), filas.getInt("elo"));
            }
        } catch (SQLException e) {
            System.err.println("[DB] Error al leer el Salón de la Fama: " + e.getMessage());
            return Map.of();
        }
        return elos;
    }

    @Override
    public void guardar(String codigoSala, List<ResultadoElo> resultados) {
        try (Connection conexion = conexiones.abrir()) {
            conexion.setAutoCommit(false);
            try (PreparedStatement actualizar = conexion.prepareStatement(
                         "UPDATE clientes SET elo = ? WHERE usuario = ?");
                 PreparedStatement anotar = conexion.prepareStatement(
                         "INSERT INTO historial_elo (usuario, sala, lugar, antes, cambio, despues) "
                                 + "VALUES (?, ?, ?, ?, ?, ?)")) {
                for (ResultadoElo resultado : resultados) {
                    actualizar.setInt(1, resultado.despues());
                    actualizar.setString(2, resultado.usuario());
                    actualizar.executeUpdate();

                    anotar.setString(1, resultado.usuario());
                    anotar.setString(2, codigoSala);
                    anotar.setInt(3, resultado.lugar());
                    anotar.setInt(4, resultado.antes());
                    anotar.setInt(5, resultado.cambio());
                    anotar.setInt(6, resultado.despues());
                    anotar.executeUpdate();
                }
                conexion.commit();
            } catch (SQLException e) {
                conexion.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("[DB] Error al guardar el ELO de la sala " + codigoSala + ": " + e.getMessage());
        }
    }
}
