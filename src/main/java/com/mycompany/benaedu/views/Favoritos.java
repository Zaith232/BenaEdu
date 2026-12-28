package com.mycompany.benaedu.views;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.UIManager;

/** Pantalla inicial con una tarjeta por cada vista favorita del usuario. */
public class Favoritos extends JPanel {

    /** Crea las tarjetas en el orden recibido.
     * @param vistas nombre de cada vista favorita y el módulo al que pertenece
     * @param abrir acción al elegir una tarjeta
     * @param quitar acción al pulsar la estrella de una tarjeta
     */
    public Favoritos(Map<String, String> vistas, Consumer<String> abrir, Consumer<String> quitar) {
        super(new BorderLayout());
        Color fondo = UIManager.getColor("BenaEdu.tarjeta");
        setBackground(fondo);
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        if (vistas.isEmpty()) {
            JLabel vacio = new JLabel("<html><center><b>Aún no tienes favoritos</b><br><br>Abre una vista del menú y pulsa "
                    + "“☆ Agregar a favoritos”<br>para tenerla aquí a un clic.</center></html>", SwingConstants.CENTER);
            vacio.setFont(new Font("Segoe UI", Font.PLAIN, 16));
            vacio.setForeground(UIManager.getColor("BenaEdu.texto"));
            add(vacio, BorderLayout.CENTER);
            return;
        }
        JPanel tarjetas = new JPanel(new GridLayout(0, 3, 16, 16));
        tarjetas.setOpaque(false);
        vistas.forEach((nombre, modulo) -> tarjetas.add(crearTarjeta(nombre, modulo, abrir, quitar)));
        JPanel arriba = new JPanel(new BorderLayout());
        arriba.setBackground(fondo);
        arriba.add(tarjetas, BorderLayout.NORTH);
        JScrollPane desplazable = new JScrollPane(arriba, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        desplazable.setBorder(BorderFactory.createEmptyBorder());
        desplazable.getVerticalScrollBar().setUnitIncrement(16);
        add(desplazable, BorderLayout.CENTER);
    }

    private static JPanel crearTarjeta(String nombre, String modulo, Consumer<String> abrir, Consumer<String> quitar) {
        JPanel tarjeta = new JPanel(new BorderLayout());
        tarjeta.setBackground(UIManager.getColor("BenaEdu.fondo"));
        tarjeta.setBorder(BorderFactory.createLineBorder(UIManager.getColor("BenaEdu.linea"), 1, true));

        JButton principal = new JButton("<html><b>" + nombre + "</b><br><small>" + modulo + "</small></html>");
        principal.setHorizontalAlignment(SwingConstants.LEFT);
        principal.setToolTipText("Abrir " + nombre);
        principal.getAccessibleContext().setAccessibleName("Abrir " + nombre);
        estilizar(principal, 14, "BenaEdu.titulo");
        principal.addActionListener(e -> abrir.accept(nombre));

        JButton estrella = new JButton("★");
        estrella.setToolTipText("Quitar de favoritos");
        estrella.getAccessibleContext().setAccessibleName("Quitar " + nombre + " de favoritos");
        estilizar(estrella, 20, "BenaEdu.enlace");
        estrella.setFont(new Font("Segoe UI Symbol", Font.PLAIN, 20)); // Segoe UI no incluye la estrella
        estrella.addActionListener(e -> quitar.accept(nombre));

        tarjeta.add(principal, BorderLayout.CENTER);
        tarjeta.add(estrella, BorderLayout.EAST);
        tarjeta.setPreferredSize(new java.awt.Dimension(200, 90));
        return tarjeta;
    }

    private static void estilizar(JButton boton, int tamano, String color) {
        boton.putClientProperty("JButton.buttonType", "toolBarButton");
        boton.setFont(new Font("Segoe UI", Font.PLAIN, tamano));
        boton.setForeground(UIManager.getColor(color));
        boton.setMargin(new java.awt.Insets(8, 12, 8, 12));
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }
}
