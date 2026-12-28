package com.mycompany.benaedu.views;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.swing.table.DefaultTableModel;

/** Consulta pólizas contables con sus partidas y las dibuja paginadas. */
final class FormatoPolizas implements Printable {
    static final String[] COLUMNAS = {"Tipo", "Descripción Tipo", "Póliza", "Fecha", "Período", "Moneda", "Concepto Póliza",
        "Usuario", "Partida", "Cuenta", "Nombre Cuenta", "Concepto", "Cargo", "Abono"};
    /** Renglones que caben entre el encabezado de la hoja y el número de página. */
    static final int RENGLONES = 60;
    private static final int ALTO = 11;
    private static final int RENGLONES_ENCABEZADO = 3;

    /** Documentos que dejan su folio en la póliza; facturas de venta y recibos de almacén no lo guardan. */
    enum Documento { FACTURA_PROVEEDOR, CHEQUE, PAGO_CLIENTE }

    /** Criterios de búsqueda; con documento se ignoran tipo, números y fechas. Los nulos no filtran. */
    record Filtro(String cia, String tipo, Integer desde, Integer hasta, Date inicio, Date fin, String folio, Documento documento) { }

    private enum Clase { ENCABEZADO, PARTIDA, TOTAL, ESPACIO }
    private record Renglon(Clase clase, Object[] fila, boolean continuacion, double cargos, double abonos) { }

    private final String compania;
    private final String emision = new SimpleDateFormat("dd/MM/yyyy HH:mm").format(new Date());
    private final List<List<Renglon>> paginas = new ArrayList<>();

    /**
     * @param compania nombre que encabeza cada hoja
     * @param filas partidas en el orden de {@link #COLUMNAS}, con las de cada póliza juntas
     * @param unaPorPagina verdadero para empezar cada póliza en una hoja nueva
     */
    FormatoPolizas(String compania, List<Object[]> filas, boolean unaPorPagina) {
        this.compania = compania;
        int i = 0;
        while (i < filas.size()) {
            Object[] primera = filas.get(i);
            // Encabezado, una partida y su total deben caber juntos.
            if (paginas.isEmpty() || unaPorPagina || libres() < RENGLONES_ENCABEZADO + 2) paginas.add(new ArrayList<>());
            agregar(new Renglon(Clase.ENCABEZADO, primera, false, 0, 0));
            double cargos = 0, abonos = 0;
            for (; i < filas.size() && mismaPoliza(primera, filas.get(i)); i++) {
                Object[] fila = filas.get(i);
                boolean ultima = i + 1 == filas.size() || !mismaPoliza(primera, filas.get(i + 1));
                if (libres() < (ultima ? 2 : 1)) {
                    paginas.add(new ArrayList<>());
                    agregar(new Renglon(Clase.ENCABEZADO, primera, true, 0, 0));
                }
                agregar(new Renglon(Clase.PARTIDA, fila, false, 0, 0));
                cargos += (Double) fila[12];
                abonos += (Double) fila[13];
            }
            agregar(new Renglon(Clase.TOTAL, primera, false, cargos, abonos));
            if (libres() > 0) agregar(new Renglon(Clase.ESPACIO, primera, false, 0, 0));
        }
    }

    private void agregar(Renglon renglon) { paginas.getLast().add(renglon); }

    private int libres() {
        return RENGLONES - paginas.getLast().stream().mapToInt(FormatoPolizas::alto).sum();
    }

    private static int alto(Renglon renglon) { return renglon.clase() == Clase.ENCABEZADO ? RENGLONES_ENCABEZADO : 1; }

    private static boolean mismaPoliza(Object[] a, Object[] b) {
        return Arrays.equals(new Object[]{a[0], a[2], a[3]}, new Object[]{b[0], b[2], b[3]});
    }

    int paginas() { return paginas.size(); }

    /** Partidas repartidas entre todas las hojas; para pruebas. */
    long dibujadas() { return paginas.stream().flatMap(List::stream).filter(r -> r.clase() == Clase.PARTIDA).count(); }

    /** Renglones de la hoja más llena; para pruebas. */
    int maximo() { return paginas.stream().mapToInt(p -> p.stream().mapToInt(FormatoPolizas::alto).sum()).max().orElse(0); }

    /**
     * Obtiene las partidas de las pólizas; el signo de MTO distingue cargo (positivo) de abono (negativo).
     * @param con conexión abierta
     * @param filtro criterios de selección
     * @return renglones en el orden de {@link #COLUMNAS}
     * @throws SQLException si falla la consulta
     */
    static List<Object[]> consultar(Connection con, Filtro filtro) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT g.TPOL, (SELECT MAX(t.DES) FROM tmclas t WHERE t.TBL='TPOL' AND t.CVE=g.TPOL), "
                + "g.NPOL, DATE_FORMAT(g.FPOL,'%d/%m/%Y'), CONCAT(g.NPER,'/',g.ANO), g.CMON, g.CPOL, g.USER, d.NPAR, d.CCTA, c.CDES, "
                // Captura de Pólizas guarda la explicación en CONC; el sistema anterior, en CPAR.
                + "COALESCE(NULLIF(d.CPAR,''),d.CONC), d.MTO FROM tgpol g "
                + "JOIN tdpol d ON d.CIA=g.CIA AND d.TPOL=g.TPOL AND d.NPOL=g.NPOL AND d.FPOL=g.FPOL "
                + "LEFT JOIN (SELECT CCTA, MAX(CDES) CDES FROM tmctas WHERE CIA=? GROUP BY CCTA) c ON c.CCTA=d.CCTA WHERE g.CIA=?");
        List<Object> valores = new ArrayList<>(List.of(filtro.cia(), filtro.cia()));
        if (filtro.documento() != null) {
            switch (filtro.documento()) {
                case FACTURA_PROVEEDOR -> {
                    sql.append(" AND g.TPOL='PV' AND LOCATE(?,g.CPOL)=1");
                    valores.add("F:" + filtro.folio() + "-");
                }
                case CHEQUE -> {
                    sql.append(" AND g.TPOL='EP' AND EXISTS (SELECT 1 FROM tdpol q WHERE q.CIA=g.CIA AND q.TPOL=g.TPOL "
                            + "AND q.NPOL=g.NPOL AND q.FPOL=g.FPOL AND q.CPAR=?)");
                    valores.add("CHEQUE NUMERO: " + filtro.folio());
                }
                case PAGO_CLIENTE -> {
                    sql.append(" AND g.TPOL='RP' AND (LOCATE(?,g.CPOL)=1 OR g.CPOL=?)");
                    valores.add("Recepción Pago " + filtro.folio() + " ");
                    valores.add("Deposito No. " + filtro.folio());
                }
            }
        } else {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd");
            agregarFiltro(sql, valores, " AND g.TPOL=?", filtro.tipo());
            agregarFiltro(sql, valores, " AND g.NPOL>=?", filtro.desde());
            agregarFiltro(sql, valores, " AND g.NPOL<=?", filtro.hasta());
            agregarFiltro(sql, valores, " AND g.FPOL>=?", filtro.inicio() == null ? null : iso.format(filtro.inicio()));
            agregarFiltro(sql, valores, " AND g.FPOL<=?", filtro.fin() == null ? null : iso.format(filtro.fin()));
        }
        sql.append(" ORDER BY g.FPOL, g.TPOL, g.NPOL, d.NPAR");
        try (var ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < valores.size(); i++) ps.setObject(i + 1, valores.get(i));
            try (var rs = ps.executeQuery()) {
                List<Object[]> filas = new ArrayList<>();
                while (rs.next()) {
                    double monto = rs.getDouble(13);
                    filas.add(new Object[]{rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getString(8), rs.getInt(9), rs.getString(10), rs.getString(11),
                        rs.getString(12), Math.max(monto, 0.0), Math.max(-monto, 0.0)});
                }
                return filas;
            }
        }
    }

    private static void agregarFiltro(StringBuilder sql, List<Object> valores, String condicion, Object valor) {
        if (valor == null) return;
        sql.append(condicion);
        valores.add(valor);
    }

    /** Datos que se exportan a Excel. */
    static DefaultTableModel modelo(List<Object[]> filas) {
        return new DefaultTableModel(filas.toArray(Object[][]::new), COLUMNAS);
    }

    @Override public int print(Graphics graphics, PageFormat formato, int pagina) {
        if (pagina < 0 || pagina >= paginas.size()) return NO_SUCH_PAGE;
        Graphics2D g = (Graphics2D) graphics;
        g.translate(formato.getImageableX(), formato.getImageableY());
        letra(g, Font.BOLD, 12);
        texto(g, compania, 35, 30, 330);
        letra(g, Font.PLAIN, 8);
        derecha(g, "Emisión: " + emision, 540, 30);
        letra(g, Font.BOLD, 10);
        g.drawString("IMPRESIÓN DE PÓLIZAS", 35, 45);
        g.drawLine(35, 52, 540, 52);
        int y = 66;
        for (Renglon renglon : paginas.get(pagina)) {
            Object[] f = renglon.fila();
            switch (renglon.clase()) {
                case ENCABEZADO -> {
                    letra(g, Font.BOLD, 8);
                    texto(g, "Póliza: " + f[0] + " " + f[2] + (f[1] == null ? "" : " - " + f[1])
                            + (renglon.continuacion() ? " (continuación)" : ""), 35, y, 265);
                    letra(g, Font.PLAIN, 8);
                    texto(g, "Fecha: " + f[3] + "   Período: " + vacio(f[4]) + "   Moneda: " + vacio(f[5]), 305, y, 235);
                    texto(g, "Concepto: " + vacio(f[6]), 35, y + ALTO, 380);
                    texto(g, "Usuario: " + vacio(f[7]), 420, y + ALTO, 120);
                    letra(g, Font.BOLD, 7);
                    int titulos = y + 2 * ALTO;
                    g.drawString("No.", 35, titulos);
                    g.drawString("CUENTA", 55, titulos);
                    g.drawString("NOMBRE", 135, titulos);
                    g.drawString("CONCEPTO", 260, titulos);
                    derecha(g, "CARGO", 475, titulos);
                    derecha(g, "ABONO", 540, titulos);
                    g.drawLine(35, titulos + 2, 540, titulos + 2);
                }
                case PARTIDA -> {
                    letra(g, Font.PLAIN, 7);
                    g.drawString(String.valueOf(f[8]), 35, y);
                    texto(g, vacio(f[9]), 55, y, 77);
                    texto(g, vacio(f[10]), 135, y, 120);
                    texto(g, vacio(f[11]), 260, y, 155);
                    if ((Double) f[12] != 0) derecha(g, importe((Double) f[12]), 475, y);
                    if ((Double) f[13] != 0) derecha(g, importe((Double) f[13]), 540, y);
                }
                case TOTAL -> {
                    letra(g, Font.BOLD, 7);
                    g.drawLine(420, y - 8, 540, y - 8);
                    derecha(g, "TOTAL", 415, y);
                    derecha(g, importe(renglon.cargos()), 475, y);
                    derecha(g, importe(renglon.abonos()), 540, y);
                }
                case ESPACIO -> { }
            }
            y += alto(renglon) * ALTO;
        }
        letra(g, Font.PLAIN, 8);
        derecha(g, "Página " + (pagina + 1) + " de " + paginas.size(), 540, 745);
        return PAGE_EXISTS;
    }

    private static void letra(Graphics2D g, int estilo, int tamano) { g.setFont(new Font(Font.SANS_SERIF, estilo, tamano)); }

    private static void derecha(Graphics2D g, String valor, int x, int y) {
        g.drawString(valor, x - g.getFontMetrics().stringWidth(valor), y);
    }

    private static void texto(Graphics2D g, String valor, int x, int y, int ancho) {
        FontMetrics medida = g.getFontMetrics();
        if (medida.stringWidth(valor) > ancho) {
            while (!valor.isEmpty() && medida.stringWidth(valor + "...") > ancho) valor = valor.substring(0, valor.length() - 1);
            valor += "...";
        }
        g.drawString(valor, x, y);
    }

    private static String vacio(Object valor) { return valor == null ? "" : valor.toString(); }

    private static String importe(double valor) { return String.format(Locale.US, "%,.2f", valor); }
}
