package com.mycompany.benaedu.views;

import com.mycompany.benaedu.db.ConDB;
import java.util.ArrayList;
import java.util.List;

/** Prueba la paginación de pólizas y, con el argumento "bd", las consultas de solo lectura. */
public final class FormatoPolizasTest {
    private FormatoPolizasTest() { }

    public static void main(String[] args) throws Exception {
        comprobar(new FormatoPolizas("X", polizas(3, 4), false).paginas() == 1, "Tres pólizas cortas caben en una hoja");
        comprobar(new FormatoPolizas("X", polizas(3, 4), true).paginas() == 3, "Una póliza por página");
        comprobar(new FormatoPolizas("X", List.of(), false).paginas() == 0, "Sin partidas no hay hojas");
        var hoja = VentanaImpresion.formatoHoja();
        // Alrededor del límite de la hoja ningún tamaño debe perder partidas ni pasarse de renglones.
        for (int partidas = 1; partidas <= 180; partidas++) {
            var formato = new FormatoPolizas("X", polizas(2, partidas), false);
            comprobar(formato.dibujadas() == 2 * partidas, "Partidas perdidas con " + partidas);
            comprobar(formato.maximo() <= FormatoPolizas.RENGLONES, "Hoja desbordada con " + partidas);
        }
        var larga = new FormatoPolizas("X", polizas(1, 166), false);
        comprobar(VentanaImpresion.dibujar(larga, hoja, larga.paginas() - 1) != null, "Última página");
        comprobar(VentanaImpresion.dibujar(larga, hoja, larga.paginas()) == null, "Página inexistente");

        if (args.length > 0 && args[0].equals("bd")) {
            try (var con = ConDB.getConnection()) {
                revisar(FormatoPolizas.consultar(con, new FormatoPolizas.Filtro("12", "RP", 58563, 58563, null, null, "", null)), 58563, 2);
                revisar(FormatoPolizas.consultar(con, documento("366", FormatoPolizas.Documento.FACTURA_PROVEEDOR)), 20001, 5);
                revisar(FormatoPolizas.consultar(con, documento("3249", FormatoPolizas.Documento.CHEQUE)), 20000, 3);
                revisar(FormatoPolizas.consultar(con, documento("24991", FormatoPolizas.Documento.PAGO_CLIENTE)), 58563, 2);
            }
        }
        System.out.println("FormatoPolizasTest correcto");
    }

    private static FormatoPolizas.Filtro documento(String folio, FormatoPolizas.Documento tipo) {
        return new FormatoPolizas.Filtro("12", null, null, null, null, null, folio, tipo);
    }

    private static void revisar(List<Object[]> filas, int poliza, int partidas) {
        var propias = filas.stream().filter(f -> f[2].equals(poliza)).toList();
        comprobar(propias.size() == partidas, "Póliza " + poliza + ": " + propias.size() + " partidas");
        double diferencia = propias.stream().mapToDouble(f -> (Double) f[12] - (Double) f[13]).sum();
        comprobar(Math.abs(diferencia) < 0.01, "Póliza " + poliza + " descuadrada");
    }

    private static List<Object[]> polizas(int cuantas, int partidas) {
        List<Object[]> filas = new ArrayList<>();
        for (int p = 1; p <= cuantas; p++) {
            for (int i = 1; i <= partidas; i++) {
                filas.add(new Object[]{"DR", "DIARIO", p, "01/12/2026", "12/2026", "MXP", "Prueba", "x", i, "12-1", null, "Partida", 1.0, 0.0});
            }
        }
        return filas;
    }

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
