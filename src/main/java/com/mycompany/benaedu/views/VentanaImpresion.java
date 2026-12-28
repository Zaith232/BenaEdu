package com.mycompany.benaedu.views;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.MessageFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.TableModel;

/** Opciones comunes de los botones Imprimir: previsualizar, exportar a Excel e imprimir. */
final class VentanaImpresion {
    private static final int MARGEN = 18;
    private static final double ZOOM = 1.25;
    private static final int NITIDEZ = 2;

    private final String titulo;
    private final Printable documento;
    private final TableModel datos;
    private final PageFormat hoja = formatoHoja();

    private VentanaImpresion(String titulo, Printable documento, TableModel datos) {
        this.titulo = titulo;
        this.documento = documento;
        this.datos = datos;
    }

    /**
     * Abre la ventana de opciones de un documento.
     * @param padre pantalla o diálogo que contiene el botón
     * @param titulo nombre del documento, del trabajo de impresión y del archivo sugerido
     * @param documento hojas a dibujar; debe admitir páginas repetidas y en cualquier orden
     * @param datos renglones que se exportan a Excel
     */
    static void mostrar(Component padre, String titulo, Printable documento, TableModel datos) {
        new VentanaImpresion(titulo, documento, datos).abrirOpciones(padre);
    }

    /** Abre la ventana para una pantalla sin formato propio: imprime su tabla a lo ancho de la hoja. */
    static void mostrar(Component padre, String titulo, TableModel datos) {
        if (datos.getRowCount() == 0) {
            JOptionPane.showMessageDialog(padre, "No hay datos para imprimir.", "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }
        JTable tabla = new JTable(datos);
        tabla.setBackground(Color.WHITE);
        tabla.setForeground(Color.BLACK);
        tabla.setGridColor(Color.LIGHT_GRAY);
        tabla.setShowGrid(true);
        tabla.getTableHeader().setBackground(Color.WHITE);
        tabla.getTableHeader().setForeground(Color.BLACK);
        tabla.setSize(tabla.getPreferredSize());
        tabla.doLayout();
        tabla.getTableHeader().setSize(tabla.getTableHeader().getPreferredSize());
        mostrar(padre, titulo, deTabla(tabla, titulo, "Página {0}"), datos);
    }

    /** El Printable de JTable no puede retroceder de página, así que se crea uno por hoja. */
    static Printable deTabla(JTable tabla, String encabezado, String pie) {
        return (g, formato, pagina) -> tabla.getPrintable(JTable.PrintMode.FIT_WIDTH,
                new MessageFormat(encabezado), new MessageFormat(pie)).print(g, formato, pagina);
    }

    private void abrirOpciones(Component padre) {
        JDialog dialogo = crearDialogo(padre, "Imprimir");
        JButton previsualizar = new JButton("Previsualizar");
        JButton excel = new JButton("Exportar a Excel");
        JButton imprimir = new JButton("Imprimir");
        JButton cerrar = new JButton("Cerrar");
        previsualizar.addActionListener(e -> previsualizar(dialogo));
        excel.addActionListener(e -> exportar(dialogo));
        imprimir.addActionListener(e -> imprimir(dialogo));
        cerrar.addActionListener(e -> dialogo.dispose());

        JPanel contenido = new JPanel(new GridLayout(0, 1, 0, 10));
        contenido.setBorder(BorderFactory.createEmptyBorder(16, 24, 16, 24));
        contenido.add(new JLabel(titulo, SwingConstants.CENTER));
        for (JButton boton : new JButton[]{previsualizar, excel, imprimir, cerrar}) {
            boton.setPreferredSize(new Dimension(260, 38));
            contenido.add(boton);
        }
        dialogo.setContentPane(contenido);
        dialogo.getRootPane().setDefaultButton(previsualizar);
        EstiloContenido.aplicar(dialogo);
        dialogo.pack();
        dialogo.setLocationRelativeTo(padre);
        dialogo.setVisible(true);
    }

    private void previsualizar(Component padre) {
        JDialog dialogo = crearDialogo(padre, "Previsualización - " + titulo);
        JLabel numero = new JLabel();
        JButton anterior = new JButton("Anterior");
        JButton siguiente = new JButton("Siguiente");
        JButton excel = new JButton("Exportar a Excel");
        JButton imprimir = new JButton("Imprimir");
        JButton cerrar = new JButton("Cerrar");
        Hoja vista = new Hoja();
        JScrollPane panel = new JScrollPane(vista);
        int[] pagina = {0};
        // Las páginas se dibujan al llegar a ellas: una reimpresión puede tener miles de recibos.
        Runnable actualizar = () -> {
            try {
                vista.imagen = dibujar(documento, hoja, pagina[0]);
                siguiente.setEnabled(dibujar(documento, hoja, pagina[0] + 1) != null);
            } catch (PrinterException | RuntimeException ex) {
                vista.imagen = null;
                siguiente.setEnabled(false);
                error(dialogo, "Error al previsualizar: ", ex);
            }
            anterior.setEnabled(pagina[0] > 0);
            numero.setText("Página " + (pagina[0] + 1));
            vista.repaint();
            panel.getVerticalScrollBar().setValue(0);
        };
        anterior.addActionListener(e -> { pagina[0]--; actualizar.run(); });
        siguiente.addActionListener(e -> { pagina[0]++; actualizar.run(); });
        excel.addActionListener(e -> exportar(dialogo));
        imprimir.addActionListener(e -> imprimir(dialogo));
        cerrar.addActionListener(e -> dialogo.dispose());

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));
        for (Component c : new Component[]{anterior, numero, siguiente, excel, imprimir, cerrar}) botones.add(c);
        JPanel contenido = new JPanel(new BorderLayout());
        contenido.add(botones, BorderLayout.NORTH);
        contenido.add(panel, BorderLayout.CENTER);
        dialogo.setContentPane(contenido);
        EstiloContenido.aplicar(dialogo);
        actualizar.run();
        Rectangle pantalla = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        dialogo.setSize(Math.min(860, pantalla.width), Math.min(1100, pantalla.height));
        dialogo.setLocationRelativeTo(null);
        dialogo.setVisible(true);
    }

    private void imprimir(Component padre) {
        try {
            PrinterJob trabajo = PrinterJob.getPrinterJob();
            trabajo.setJobName(titulo);
            trabajo.setPrintable(documento, hoja);
            if (trabajo.printDialog()) {
                trabajo.print();
                JOptionPane.showMessageDialog(padre, "Documento enviado a la impresora.", "Éxito", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (PrinterException | RuntimeException ex) {
            error(padre, "Error al imprimir: ", ex);
        }
    }

    private void exportar(Component padre) {
        JFileChooser selector = new JFileChooser();
        selector.setFileFilter(new FileNameExtensionFilter("Libro de Excel (*.xlsx)", "xlsx"));
        selector.setSelectedFile(new File(titulo.replaceAll("[\\\\/:*?\"<>|]", "-") + ".xlsx"));
        if (selector.showSaveDialog(padre) != JFileChooser.APPROVE_OPTION) return;
        File archivo = selector.getSelectedFile();
        if (!archivo.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
            archivo = new File(archivo.getPath() + ".xlsx");
        }
        if (archivo.exists() && JOptionPane.showConfirmDialog(padre, "Ya existe " + archivo.getName() + ". ¿Desea reemplazarlo?",
                "Exportar a Excel", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            Files.write(archivo.toPath(), libroExcel(datos));
            JOptionPane.showMessageDialog(padre, "Archivo guardado en:\n" + archivo, "Éxito", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException | RuntimeException ex) {
            error(padre, "No se pudo guardar el archivo. Si está abierto en Excel, ciérrelo e intente de nuevo.\n", ex);
        }
    }

    /** Dibuja una página como imagen, recortada al área imprimible; nulo si la página no existe. */
    static BufferedImage dibujar(Printable documento, PageFormat hoja, int pagina) throws PrinterException {
        int ancho = (int) Math.ceil(hoja.getWidth() * NITIDEZ), alto = (int) Math.ceil(hoja.getHeight() * NITIDEZ);
        BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = imagen.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, ancho, alto);
            g.setColor(Color.BLACK);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.scale(NITIDEZ, NITIDEZ);
            g.clip(new java.awt.geom.Rectangle2D.Double(hoja.getImageableX(), hoja.getImageableY(),
                    hoja.getImageableWidth(), hoja.getImageableHeight()));
            return documento.print(g, hoja, pagina) == Printable.PAGE_EXISTS ? imagen : null;
        } finally {
            g.dispose();
        }
    }

    /** Hoja vertical; los formatos miden hasta 540 x 750 puntos y no caben con el margen normal de una pulgada. */
    static PageFormat formatoHoja() {
        PrinterJob trabajo = PrinterJob.getPrinterJob();
        PageFormat formato = trabajo.defaultPage();
        formato.setOrientation(PageFormat.PORTRAIT);
        Paper papel = formato.getPaper();
        papel.setImageableArea(MARGEN, MARGEN, papel.getWidth() - 2 * MARGEN, papel.getHeight() - 2 * MARGEN);
        formato.setPaper(papel);
        return trabajo.validatePage(formato);
    }

    /** Genera un libro .xlsx de una hoja: encabezados en negritas, importes como número y lo demás como texto. */
    static byte[] libroExcel(TableModel datos) throws IOException {
        StringBuilder columnas = new StringBuilder("<cols>");
        StringBuilder filas = new StringBuilder("<row>");
        for (int c = 0; c < datos.getColumnCount(); c++) {
            int ancho = datos.getColumnName(c).length();
            for (int f = 0; f < datos.getRowCount(); f++) {
                Object valor = datos.getValueAt(f, c);
                if (valor != null) ancho = Math.max(ancho, valor.toString().length());
            }
            columnas.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1).append("\" width=\"")
                    .append(Math.min(ancho + 3, 60)).append("\" customWidth=\"1\"/>");
            filas.append(celdaTexto(datos.getColumnName(c), 1));
        }
        filas.append("</row>");
        for (int f = 0; f < datos.getRowCount(); f++) {
            filas.append("<row>");
            for (int c = 0; c < datos.getColumnCount(); c++) filas.append(celda(datos.getValueAt(f, c), datos.getColumnName(c)));
            filas.append("</row>");
        }

        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
        String hojas = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        String relaciones = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        String paquete = "http://schemas.openxmlformats.org/package/2006/";
        String tipo = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            parte(zip, "[Content_Types].xml", xml + "<Types xmlns=\"" + paquete + "content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + tipo + "sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + tipo + "styles+xml\"/>"
                    + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"" + tipo + "worksheet+xml\"/></Types>");
            parte(zip, "_rels/.rels", xml + "<Relationships xmlns=\"" + paquete + "relationships\"><Relationship Id=\"rId1\" Type=\""
                    + relaciones + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            parte(zip, "xl/workbook.xml", xml + "<workbook xmlns=\"" + hojas + "\" xmlns:r=\"" + relaciones
                    + "\"><sheets><sheet name=\"Datos\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            parte(zip, "xl/_rels/workbook.xml.rels", xml + "<Relationships xmlns=\"" + paquete + "relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"" + relaciones + "/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                    + "<Relationship Id=\"rId2\" Type=\"" + relaciones + "/styles\" Target=\"styles.xml\"/></Relationships>");
            // Estilos por posición: 0 normal, 1 encabezado, 2 importe (formato 4 = #,##0.00).
            parte(zip, "xl/styles.xml", xml + "<styleSheet xmlns=\"" + hojas + "\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                    + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                    + "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                    + "<cellXfs count=\"3\"><xf/><xf fontId=\"1\" applyFont=\"1\"/><xf numFmtId=\"4\" applyNumberFormat=\"1\"/></cellXfs></styleSheet>");
            parte(zip, "xl/worksheets/sheet1.xml", xml + "<worksheet xmlns=\"" + hojas + "\">" + columnas
                    + "</cols><sheetData>" + filas + "</sheetData></worksheet>");
        }
        return salida.toByteArray();
    }

    private static String celda(Object valor, String columna) {
        if (valor == null) return "<c/>";
        if (valor instanceof Integer || valor instanceof Long) return "<c><v>" + valor + "</v></c>";
        if (valor instanceof Number) return "<c s=\"2\"><v>" + valor + "</v></c>";
        String texto = valor.toString();
        // Las pantallas guardan los importes ya formateados; una cuenta contable como 110.01 no es un importe.
        if (texto.matches("-?\\d{1,3}(,\\d{3})*\\.\\d{2}") && !columna.matches("(?i).*(cuenta|cta|clave|cve|referencia).*")) {
            return "<c s=\"2\"><v>" + texto.replace(",", "") + "</v></c>";
        }
        return celdaTexto(texto, 0);
    }

    private static String celdaTexto(String texto, int estilo) {
        String limpio = texto.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<c t=\"inlineStr\" s=\"" + estilo + "\"><is><t xml:space=\"preserve\">" + limpio + "</t></is></c>";
    }

    private static void parte(ZipOutputStream zip, String nombre, String contenido) throws IOException {
        zip.putNextEntry(new ZipEntry(nombre));
        zip.write(contenido.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static JDialog crearDialogo(Component padre, String titulo) {
        Window ventana = padre instanceof Window w ? w : SwingUtilities.getWindowAncestor(padre);
        JDialog dialogo = new JDialog(ventana, titulo, Dialog.ModalityType.APPLICATION_MODAL);
        dialogo.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialogo.getRootPane().registerKeyboardAction(e -> dialogo.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        return dialogo;
    }

    private static void error(Component padre, String mensaje, Exception ex) {
        JOptionPane.showMessageDialog(padre, mensaje + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
    }

    /** Página centrada sobre el fondo de la previsualización. */
    private final class Hoja extends JComponent {
        private BufferedImage imagen;
        private final int ancho = (int) (hoja.getWidth() * ZOOM), alto = (int) (hoja.getHeight() * ZOOM);

        @Override public Dimension getPreferredSize() { return new Dimension(ancho + 20, alto + 20); }

        @Override protected void paintComponent(Graphics g) {
            if (imagen == null) return;
            ((Graphics2D) g).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int x = Math.max(10, (getWidth() - ancho) / 2);
            g.drawImage(imagen, x, 10, ancho, alto, null);
            g.setColor(Color.GRAY);
            g.drawRect(x, 10, ancho, alto);
        }
    }
}
