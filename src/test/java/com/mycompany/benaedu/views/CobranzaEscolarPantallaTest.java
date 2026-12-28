package com.mycompany.benaedu.views;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Comprueba secciones y detalle del cobro sin base de datos ni cobros reales. */
public final class CobranzaEscolarPantallaTest {
    private CobranzaEscolarPantallaTest() { }

    /** Simula seleccionar y retirar un concepto y verifica el resumen compartido. */
    public static void main(String[] args) throws Exception {
        verificarOrdenColegiaturas();
        verificarImportes();
        verificarAnualidad();
        SwingUtilities.invokeAndWait(() -> {
            com.mycompany.benaedu.Tema.aplicar();
            JPanel panel = new Cobranza_Escolar("Prueba", false);
            var componentes = new ArrayList<Component>();
            recorrer(panel, componentes);
            JComboBox<?> secciones = componentes.stream().filter(c -> c instanceof JComboBox<?> combo
                    && combo.getItemCount() == 4 && "12100".equals(combo.getItemAt(0)))
                    .map(c -> (JComboBox<?>) c).findFirst().orElseThrow();
            String[] claves = {"12100", "12200", "12300", "12400"};
            String[] etiquetas = {"PRES", "PRIM", "SEC", "BACH"};
            for (int i = 0; i < claves.length; i++) {
                if (!claves[i].equals(secciones.getItemAt(i))
                        || !etiquetas[i].equals(Cobranza_Escolar.formatoSeccion(claves[i])))
                    throw new AssertionError("Sección incorrecta");
            }
            JTable resumen = componentes.stream().filter(c -> "resumenConceptosPago".equals(c.getName()))
                    .map(c -> (JTable) c).findFirst().orElseThrow();
            var tablas = componentes.stream().filter(c -> c instanceof JTable t && t.getColumnCount() == 9)
                    .map(c -> (JTable) c).toList();
            JTable adeudos = tablas.get(0);
            JTable seleccionados = componentes.stream().filter(c -> "conceptosAPagar".equals(c.getName()))
                    .map(c -> (JTable) c).findFirst().orElseThrow();
            ((DefaultTableModel) adeudos.getModel()).addRow(new Object[]{
                    "COL01", "Colegiatura", "2,520.00", "0.00", "2,520.00", "1", "2026-10-31", "2627", "O"});
            dobleClic(adeudos);
            if (resumen.getModel() != seleccionados.getModel() || resumen.getRowCount() != 1
                    || !"Colegiatura".equals(resumen.getValueAt(0, 1))
                    || resumen.isCellEditable(0, 4)) throw new AssertionError("Detalle incorrecto");
            if (args.length == 1 && "--render".equals(args[0])) {
                JTabbedPane pestanas = componentes.stream().filter(c -> c instanceof JTabbedPane tabs
                        && tabs.getTabCount() == 3).map(c -> (JTabbedPane) c).findFirst().orElseThrow();
                pestanas.setSelectedIndex(1);
                panel.setSize(920, 650);
                distribuir(panel);
                var imagen = new java.awt.image.BufferedImage(920, 650, java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g = imagen.createGraphics(); panel.printAll(g); g.dispose();
                try { javax.imageio.ImageIO.write(imagen, "png", new java.io.File("target/cobranza-listado-prueba.png")); }
                catch (java.io.IOException ex) { throw new RuntimeException(ex); }
            }
            if (!"2,520.00".equals(seleccionados.getValueAt(0, 12))) throw new AssertionError("Columnas desordenadas");
            var modelo = (DefaultTableModel) seleccionados.getModel();
            modelo.insertRow(0, cargo("Voleibol", "O", "2026-12-27"));
            dobleClic(seleccionados);
            if (modelo.getRowCount() != 1 || adeudos.getRowCount() != 0)
                throw new AssertionError("Un concepto capturado no debe pasar a los adeudos");
            dobleClic(seleccionados);
            if (resumen.getRowCount() != 0 || adeudos.getRowCount() != 1)
                throw new AssertionError("Resumen desactualizado al retirar concepto");
        });
        System.out.println("OK: cuatro secciones, abreviaturas y listado sincronizado del cobro.");
    }

    /** Diciembre exige noviembre; los conceptos que no son colegiatura no se bloquean. */
    private static void verificarOrdenColegiaturas() {
        var pendientes = new DefaultTableModel(0, 19);
        pendientes.addRow(cargo("Libros", "O", "2026-08-31"));
        pendientes.addRow(cargo("Diciembre", "C", "2026-12-31"));
        pendientes.addRow(cargo("Noviembre", "C", "2026-11-30"));
        for (String vence : new String[]{"2026-12-31", "2027-01-31"}) {
            String falta = Cobranza_Escolar.colegiaturaAnteriorPendiente(pendientes, "C", vence);
            if (falta == null || !falta.startsWith("Noviembre"))
                throw new AssertionError("Permitió saltarse noviembre: " + falta);
        }
        if (Cobranza_Escolar.colegiaturaAnteriorPendiente(pendientes, "C", "2026-11-30") != null
                || Cobranza_Escolar.colegiaturaAnteriorPendiente(pendientes, "O", "2027-01-31") != null)
            throw new AssertionError("Bloqueó un concepto permitido");
        pendientes.removeRow(2);
        if (Cobranza_Escolar.colegiaturaAnteriorPendiente(pendientes, "C", "2026-12-31") != null)
            throw new AssertionError("Bloqueó diciembre con noviembre ya seleccionado");
    }

    private static Object[] cargo(String descripcion, String tipo, String vence) {
        return Cobranza_Escolar.filaNueva(Cobranza_Escolar.NUEVO, "CPT", descripcion, tipo, "O",
                100, 1, 0, 0, 0, vence, vence, "2627");
    }

    /** Importes tomados de cargos reales: beca antes del recargo y ambos redondeados a pesos. */
    private static void verificarImportes() {
        double[][] casos = { // costo, cantidad, beca, recargo, importe de beca, importe de recargo, total
            {3605, 1, 10, 10, 361, 324, 3568}, {2885, 1, 0, 10, 0, 289, 3174}, {120, 3, 0, 0, 0, 0, 360}};
        for (double[] c : casos) {
            Object[] fila = Cobranza_Escolar.filaNueva(Cobranza_Escolar.NUEVO, "X", "X", "C", "O",
                    c[0], c[1], c[2], 0, c[3], "2026-12-01", "2026-12-10", "2627");
            if (Cobranza_Escolar.importe(fila[12]) != c[4] || Cobranza_Escolar.importe(fila[16]) != c[5]
                    || Cobranza_Escolar.importe(fila[4]) != c[6])
                throw new AssertionError("Importes incorrectos: " + java.util.Arrays.toString(fila));
        }
        for (double[] c : new double[][]{{0, 0}, {-1, 0}, {1, 101}}) {
            try {
                Cobranza_Escolar.filaNueva(Cobranza_Escolar.NUEVO, "X", "X", "O", "P", 100, c[0], 0, 0, c[1], "", "", "");
                throw new AssertionError("Aceptó cantidad o recargo inválido");
            } catch (IllegalArgumentException esperado) { }
        }
    }

    /** Totales de anualidades reales: 10% del ciclo, después de la beca; lo demás no se descuenta. */
    private static void verificarAnualidad() {
        double[][] casos = {{4120, 0, 45320, 4532}, {4120, 10, 40788, 4079}, {2215, 50, 12177, 1218}};
        for (double[] c : casos) {
            var modelo = new DefaultTableModel(0, 20);
            modelo.addRow(cargo("Libros", "O", "2026-08-31"));
            for (int mes = 0; mes < 11; mes++)
                modelo.addRow(Cobranza_Escolar.filaNueva(Cobranza_Escolar.NUEVO, "COL", "Mes", "C", "O",
                        c[0], 1, c[1], 0, 0, "2026-09-01", "2026-09-10", "2627"));
            Object anterior = modelo.getValueAt(1, 4);
            Cobranza_Escolar.descontarAnualidad(modelo);
            double saldo = 0, descuento = 0;
            for (int i = 1; i < 12; i++) {
                saldo += Cobranza_Escolar.importe(modelo.getValueAt(i, 4));
                descuento += Cobranza_Escolar.importe(modelo.getValueAt(i, 19));
            }
            if (Math.abs(saldo + descuento - c[2]) > 11 || descuento != Math.round((saldo + descuento) / 10)
                    || c[1] == 0 && descuento != c[3] || !"100.00".equals(modelo.getValueAt(0, 4)))
                throw new AssertionError("Anualidad incorrecta: " + saldo + " / " + descuento);
            if (!anterior.equals(Cobranza_Escolar.sinAnualidad(modelo.getDataVector().get(1).toArray())[4]))
                throw new AssertionError("No se recuperó el importe normal");
        }
    }

    private static void dobleClic(JTable tabla) {
        tabla.setRowSelectionInterval(0, 0);
        var evento = new MouseEvent(tabla, MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 2, false);
        for (var listener : tabla.getMouseListeners()) listener.mouseClicked(evento);
    }

    private static void recorrer(Component componente, java.util.List<Component> lista) {
        lista.add(componente);
        if (componente instanceof Container contenedor)
            for (Component hijo : contenedor.getComponents()) recorrer(hijo, lista);
    }

    private static void distribuir(Container contenedor) {
        contenedor.doLayout();
        for (Component hijo : contenedor.getComponents())
            if (hijo instanceof Container panel) distribuir(panel);
    }
}
