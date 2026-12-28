package com.mycompany.benaedu.views;

import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipInputStream;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import javax.xml.parsers.DocumentBuilderFactory;

/** Prueba el Excel y las páginas de la previsualización sin usar la impresora. */
public final class VentanaImpresionTest {
    private VentanaImpresionTest() { }

    public static void main(String[] args) throws Exception {
        DefaultTableModel datos = new DefaultTableModel(new String[]{"Matrícula", "Cuenta", "Nombre", "Importe", "Cantidad", "Saldo"}, 0);
        datos.addRow(new Object[]{"00123", "110.01", "Peña & <Hijos>\u0001", "1,234.50", 3, -2.5});
        datos.addRow(new Object[]{"00124", null, "=1+1", "-10.00", 0, 1000.0});
        byte[] libro = VentanaImpresion.libroExcel(datos);
        String hoja = "";
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(libro))) {
            for (var parte = zip.getNextEntry(); parte != null; parte = zip.getNextEntry()) {
                byte[] xml = zip.readAllBytes();
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xml));
                if (parte.getName().endsWith("sheet1.xml")) hoja = new String(xml, StandardCharsets.UTF_8);
            }
        }
        comprobar(hoja.contains(">00123</t>"), "La matrícula debe conservar sus ceros");
        comprobar(hoja.contains(">110.01</t>"), "La cuenta contable debe quedar como texto");
        comprobar(hoja.contains(">Peña &amp; &lt;Hijos&gt;</t>"), "El texto debe escaparse");
        comprobar(hoja.contains("<v>1234.50</v>") && hoja.contains("<v>-10.00</v>") && hoja.contains("<v>3</v>"), "Los importes deben ser números");

        for (int i = 0; i < 200; i++) datos.addRow(new Object[]{"M" + i, "", "Alumno " + i, "1.00", 1, 1.0});
        JTable tabla = new JTable(datos);
        tabla.setSize(tabla.getPreferredSize());
        tabla.doLayout();
        tabla.getTableHeader().setSize(tabla.getTableHeader().getPreferredSize());
        Printable documento = VentanaImpresion.deTabla(tabla, "Prueba", "Página {0}");
        PageFormat formato = VentanaImpresion.formatoHoja();
        comprobar(formato.getImageableWidth() >= 540 && formato.getImageableHeight() >= 750, "El formato debe caber en la hoja");
        var primera = VentanaImpresion.dibujar(documento, formato, 0);
        comprobar(VentanaImpresion.dibujar(documento, formato, 1) != null, "Debe existir la segunda página");
        comprobar(VentanaImpresion.dibujar(documento, formato, 50) == null, "No debe haber páginas de más");
        var otraVez = VentanaImpresion.dibujar(documento, formato, 0);
        int[] a = primera.getRGB(0, 0, primera.getWidth(), primera.getHeight(), null, 0, primera.getWidth());
        int[] b = otraVez.getRGB(0, 0, primera.getWidth(), primera.getHeight(), null, 0, primera.getWidth());
        comprobar(java.util.Arrays.equals(a, b), "Regresar a la primera página debe mostrar lo mismo");
        System.out.println("VentanaImpresionTest correcto");
    }

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
