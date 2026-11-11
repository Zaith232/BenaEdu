package com.mycompany.benaedu.views;

import java.awt.*;
import javax.swing.*;

/** Comprueba el estado inicial seguro de la pantalla sin conectar a la base. */
public final class InterfaseBcmPantallaTest {
    private InterfaseBcmPantallaTest() { }
    /** Valida acciones y, opcionalmente, genera una captura con --render. */
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel panel = new Interfase_Bancaria_BCM("Admin", false);
            var componentes = new java.util.ArrayList<Component>(); recorrer(panel, componentes);
            JButton aceptar = boton(componentes, "Aceptar");
            boton(componentes, "Buscar…");
            boton(componentes, "Carga");
            JButton salir = boton(componentes, "Salir");
            JRadioButton prueba = modalidad(componentes, "Prueba");
            if (!prueba.isSelected() || aceptar.isEnabled()) throw new AssertionError("Estado inicial inseguro");
            modalidad(componentes, "Final").doClick();
            if (prueba.isSelected() || aceptar.isEnabled()) throw new AssertionError("Final habilitado sin revisión");
            modalidad(componentes, "Formato p/renglones").doClick();
            if (modalidad(componentes, "Formato Continuo").isSelected()) throw new AssertionError("Formatos simultáneos");
            if (args.length == 1 && args[0].equals("--render")) {
                panel.setSize(900, 600); distribuir(panel);
                var imagen = new java.awt.image.BufferedImage(900, 600, java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g = imagen.createGraphics(); panel.printAll(g); g.dispose();
                try { javax.imageio.ImageIO.write(imagen, "png", new java.io.File("target/interfase-bcm-prueba.png")); }
                catch (java.io.IOException ex) { throw new RuntimeException(ex); }
            }
            salir.doClick();
            if (panel.isVisible()) throw new AssertionError("Salir no cerró la pantalla");
        });
        System.out.println("OK: pantalla BCM; aplicación deshabilitada hasta revisar.");
    }
    private static JButton boton(java.util.List<Component> componentes, String texto) {
        return componentes.stream().filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(boton -> texto.equals(boton.getText())).findFirst().orElseThrow();
    }
    private static JRadioButton modalidad(java.util.List<Component> componentes, String texto) {
        return componentes.stream().filter(JRadioButton.class::isInstance).map(JRadioButton.class::cast)
                .filter(boton -> texto.equals(boton.getText())).findFirst().orElseThrow();
    }
    private static void recorrer(Component c, java.util.List<Component> lista) {
        lista.add(c); if (c instanceof Container padre) for (Component hijo : padre.getComponents()) recorrer(hijo, lista);
    }
    private static void distribuir(Container c) {
        c.doLayout(); for (Component hijo : c.getComponents()) if (hijo instanceof Container padre) distribuir(padre);
    }
}
