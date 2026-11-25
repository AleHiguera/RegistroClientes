package servidor;

/** Cómo le fue a un jugador en el ELO de una partida: su lugar, cuánto tenía, cuánto cambió y cuánto le quedó. */
record ResultadoElo(String usuario, int lugar, int antes, int cambio, int despues) {
    ResultadoElo {
        if (antes + cambio != despues) {
            throw new IllegalArgumentException("El ELO de después debe ser el de antes más el cambio.");
        }
    }

    static ResultadoElo de(String usuario, int lugar, int antes, int cambio) {
        return new ResultadoElo(usuario, lugar, antes, cambio, antes + cambio);
    }
}
