package com.mycompany.benaedu.views;

import static com.mycompany.benaedu.views.Recibos_Pendientes_Facturar.*;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/** Consulta e impresión de los alumnos con cargos de tescalu sin pagar. */
public class Alumnos_Con_Adeudo extends JPanel {
    private static final String TODOS = "Todos";
    private static final String[] COLUMNAS = {"Matrícula", "Alumno", "Sección", "Grado", "Teléfono", "Cargos",
        "Vence Desde", "Días Atraso", "Adeudo"};
    private static final int[] ANCHOS = {80, 270, 60, 50, 165, 55, 90, 80, 100};
    private static final String[] COLUMNAS_DETALLE = {"Matrícula", "Alumno", "Ciclo", "Concepto", "Descripción",
        "Vencimiento", "Días Atraso", "Adeudo"};
    private static final int[] ANCHOS_DETALLE = {80, 250, 55, 75, 210, 90, 80, 100};

    private static final String NOMBRE = "COALESCE(NULLIF(a.NOMCOM,''),CONCAT_WS(' ',a.APATE,a.AMATE,a.NOMA))";

    /** Criterios de la pantalla; los textos vacíos no filtran. */
    record Filtro(String cia, String cc, String ciclo, String alumno, boolean soloVencido) { }

    private final JComboBox<String> cia = new JComboBox<>();
    private final JComboBox<String> centro = new JComboBox<>(new String[]{TODOS});
    private final JComboBox<String> ciclo = new JComboBox<>(new String[]{TODOS});
    private final JTextField alumno = new JTextField(16);
    private final JRadioButton soloVencido = new JRadioButton("Solo vencido", true);
    private final JTabbedPane pestanas = new JTabbedPane();
    private final DefaultTableModel resumen = crearModelo(COLUMNAS);
    private final DefaultTableModel detalle = crearModelo(COLUMNAS_DETALLE);
    private final JTextField numAlumnos = campoLectura("0", 6);
    private final JTextField granTotal = campoLectura("0.00", 12);
    private final DefaultTableModel sugeridos = crearModelo(new String[]{"Matrícula", "Alumno"});
    private final JTable listaSugeridos = new JTable(sugeridos);
    private final TableRowSorter<DefaultTableModel> filtroSugeridos = new TableRowSorter<>(sugeridos);
    private final JPopupMenu ventanaSugeridos = new JPopupMenu();
    /** Filtro de lo que está en pantalla, para que el encabezado impreso corresponda a los datos. */
    private Filtro filtroVista;

    /** Construye el módulo y muestra de entrada todos los adeudos vencidos. */
    public Alumnos_Con_Adeudo() {
        super(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JButton filtrar = new JButton("Filtra Información");
        JRadioButton todoPendiente = new JRadioButton("Todo lo pendiente");
        soloVencido.setToolTipText("Cargos cuya fecha de vencimiento ya pasó");
        todoPendiente.setToolTipText("Incluye las colegiaturas que todavía no vencen");
        ButtonGroup grupo = new ButtonGroup();
        grupo.add(soloVencido);
        grupo.add(todoPendiente);
        alumno.setToolTipText("Escriba para ver los alumnos con adeudo; vacío muestra todos");
        JPanel seleccion = new JPanel(new GridLayout(0, 1));
        seleccion.setBorder(BorderFactory.createTitledBorder("Datos de selección"));
        seleccion.add(fila(new JLabel("Compañía"), cia, new JLabel("C. Costos"), centro,
                new JLabel("Ciclo Escolar"), ciclo, soloVencido, todoPendiente));
        seleccion.add(fila(new JLabel("Matrícula o nombre"), alumno, filtrar));
        add(seleccion, BorderLayout.NORTH);

        pestanas.addTab("Por alumno", new JScrollPane(crearTabla(resumen, ANCHOS)));
        pestanas.addTab("Detalle de cargos", new JScrollPane(crearTabla(detalle, ANCHOS_DETALLE)));
        add(pestanas, BorderLayout.CENTER);

        JButton imprimir = new JButton("Imprimir");
        imprimir.setToolTipText("Previsualiza, exporta a Excel o imprime la pestaña visible");
        JButton salir = new JButton("Salir");
        JPanel sur = new JPanel(new BorderLayout());
        sur.add(fila(imprimir, salir), BorderLayout.WEST);
        sur.add(fila(new JLabel("Alumnos"), numAlumnos, new JLabel("Total Adeudo"), granTotal), BorderLayout.EAST);
        add(sur, BorderLayout.SOUTH);

        filtrar.addActionListener(e -> filtrar());
        configurarBusqueda();
        imprimir.addActionListener(e -> imprimir());
        salir.addActionListener(e -> {
            removeAll();
            revalidate();
            repaint();
        });
        if (cargarCatalogos()) filtrar();
        EstiloContenido.aplicar(this);
    }

    /** Muestra los alumnos con adeudo mientras se escribe; se eligen con clic o con flechas y Enter. */
    private void configurarBusqueda() {
        listaSugeridos.setRowSorter(filtroSugeridos);
        listaSugeridos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        listaSugeridos.getColumnModel().getColumn(0).setPreferredWidth(90);
        listaSugeridos.getColumnModel().getColumn(1).setPreferredWidth(330);
        JScrollPane lista = new JScrollPane(listaSugeridos);
        lista.setPreferredSize(new java.awt.Dimension(440, 220));
        // Sin foco, para que se pueda seguir escribiendo con la lista abierta.
        ventanaSugeridos.setFocusable(false);
        ventanaSugeridos.add(lista);

        alumno.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { sugerir(false); }
            @Override public void removeUpdate(DocumentEvent e) { sugerir(false); }
            @Override public void changedUpdate(DocumentEvent e) { }
        });
        alumno.addActionListener(e -> {
            if (ventanaSugeridos.isVisible() && listaSugeridos.getSelectedRow() >= 0) elegirSugerido();
            else {
                ventanaSugeridos.setVisible(false);
                filtrar();
            }
        });
        listaSugeridos.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                if (listaSugeridos.rowAtPoint(e.getPoint()) >= 0) elegirSugerido();
            }
        });
        tecla("DOWN", () -> moverSugerido(1));
        tecla("UP", () -> moverSugerido(-1));
        tecla("ESCAPE", () -> ventanaSugeridos.setVisible(false));
    }

    private void tecla(String tecla, Runnable accion) {
        alumno.getInputMap().put(KeyStroke.getKeyStroke(tecla), tecla);
        alumno.getActionMap().put(tecla, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { accion.run(); }
        });
    }

    private void sugerir(boolean aunqueEsteVacio) {
        String texto = alumno.getText().trim();
        listaSugeridos.clearSelection();
        filtroSugeridos.setRowFilter(filtroTexto(texto));
        boolean mostrar = alumno.isShowing() && listaSugeridos.getRowCount() > 0 && (aunqueEsteVacio || !texto.isEmpty());
        if (!mostrar) ventanaSugeridos.setVisible(false);
        else if (!ventanaSugeridos.isVisible()) ventanaSugeridos.show(alumno, 0, alumno.getHeight());
    }

    /** Exige todas las palabras, en cualquier orden, en la matrícula o el nombre. */
    static RowFilter<Object, Object> filtroTexto(String texto) {
        return RowFilter.andFilter(java.util.Arrays.stream(texto.trim().split("\\s+"))
                .map(palabra -> RowFilter.regexFilter("(?iu)" + java.util.regex.Pattern.quote(palabra))).toList());
    }

    private void moverSugerido(int paso) {
        if (!ventanaSugeridos.isVisible()) sugerir(true);
        if (listaSugeridos.getRowCount() == 0) return;
        int renglon = Math.clamp(listaSugeridos.getSelectedRow() + paso, 0, listaSugeridos.getRowCount() - 1);
        listaSugeridos.setRowSelectionInterval(renglon, renglon);
        listaSugeridos.scrollRectToVisible(listaSugeridos.getCellRect(renglon, 0, true));
    }

    private void elegirSugerido() {
        alumno.setText((String) listaSugeridos.getValueAt(listaSugeridos.getSelectedRow(), 0));
        ventanaSugeridos.setVisible(false);
        filtrar();
    }

    private boolean cargarCatalogos() {
        try (Connection con = conectar()) {
            leer(con, "SELECT CIA FROM tmcias ORDER BY CIA").forEach(f -> cia.addItem((String) f[0]));
            leer(con, "SELECT DISTINCT CVE FROM tgcc WHERE CVE IN ('12100','12200','12300','12400') ORDER BY CVE")
                    .forEach(f -> centro.addItem((String) f[0]));
            leer(con, "SELECT DISTINCT CESC FROM tescalu WHERE IPENMN>0 AND COALESCE(MCAN,'')='' ORDER BY CESC DESC")
                    .forEach(f -> ciclo.addItem((String) f[0]));
            leer(con, "SELECT c.MAT, MAX(" + NOMBRE + ") NOMBRE FROM tescalu c LEFT JOIN tesalum a ON a.MAT=c.MAT "
                    + "WHERE c.IPENMN>0 AND COALESCE(c.MCAN,'')='' GROUP BY c.MAT ORDER BY NOMBRE, c.MAT").forEach(sugeridos::addRow);
            cia.setSelectedItem("12");
            return true;
        } catch (SQLException ex) {
            error("Error al cargar los datos de selección: ", ex);
            return false;
        }
    }

    private void filtrar() {
        Filtro filtro = new Filtro((String) cia.getSelectedItem(), seleccionado(centro), seleccionado(ciclo),
                alumno.getText().trim(), soloVencido.isSelected());
        resumen.setRowCount(0);
        detalle.setRowCount(0);
        numAlumnos.setText("0");
        granTotal.setText("0.00");
        filtroVista = null;
        try (Connection con = conectar()) {
            List<Object[]> alumnos = consultar(con, filtro, false);
            List<Object[]> cargos = consultar(con, filtro, true);
            alumnos.forEach(resumen::addRow);
            cargos.forEach(detalle::addRow);
            numAlumnos.setText(String.valueOf(alumnos.size()));
            granTotal.setText(importe(total(alumnos)));
            filtroVista = filtro;
            if (alumnos.isEmpty()) {
                JOptionPane.showMessageDialog(this, filtro.soloVencido()
                        ? "No se encontraron adeudos vencidos.\nElija «Todo lo pendiente» para incluir lo que aún no vence."
                        : "No se encontraron alumnos con adeudo.",
                        "Información", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (SQLException ex) {
            error("Error al consultar los adeudos: ", ex);
        }
    }

    private static String seleccionado(JComboBox<String> lista) {
        return lista.getSelectedIndex() <= 0 ? "" : (String) lista.getSelectedItem();
    }

    /**
     * Obtiene los adeudos con el mismo criterio de Cobranza Escolar: saldo mayor que cero y sin cancelar.
     * Los saldos a favor no se restan. La sección y el grado son los del cargo más reciente del alumno.
     * @param con conexión abierta
     * @param filtro criterios de selección
     * @param detallado verdadero para un renglón por cargo en vez de uno por alumno
     * @return renglones en el orden de las columnas; el último valor es el adeudo
     * @throws SQLException si falla la consulta
     */
    static List<Object[]> consultar(Connection con, Filtro filtro, boolean detallado) throws SQLException {
        String reciente = "SUBSTRING_INDEX(GROUP_CONCAT(COALESCE(c.%s,'') ORDER BY c.FVEN DESC, c.IDCPT DESC SEPARATOR '\\n'),'\\n',1)";
        StringBuilder sql = new StringBuilder(detallado
                ? "SELECT c.MAT, " + NOMBRE + " NOMBRE, c.CESC, c.NCPTO, c.DCPTO, DATE_FORMAT(c.FVEN,'%d/%m/%Y'), "
                + "GREATEST(DATEDIFF(CURDATE(),c.FVEN),0), c.IPENMN "
                : "SELECT c.MAT, MAX(" + NOMBRE + ") NOMBRE, " + reciente.formatted("SECC") + ", "
                + reciente.formatted("GRADO") + ", MAX(a.TEL), COUNT(*), DATE_FORMAT(MIN(c.FVEN),'%d/%m/%Y'), "
                + "GREATEST(DATEDIFF(CURDATE(),MIN(c.FVEN)),0), SUM(c.IPENMN) ");
        sql.append("FROM tescalu c LEFT JOIN tesalum a ON a.MAT=c.MAT "
                + "WHERE c.IPENMN>0 AND COALESCE(c.MCAN,'')='' AND c.CIA=?");
        List<Object> valores = new ArrayList<>();
        valores.add(filtro.cia());
        if (!filtro.cc().isEmpty()) {
            sql.append(" AND c.CC=?");
            valores.add(filtro.cc());
        }
        if (!filtro.ciclo().isEmpty()) {
            sql.append(" AND c.CESC=?");
            valores.add(filtro.ciclo());
        }
        if (!filtro.alumno().isEmpty()) {
            sql.append(" AND (c.MAT=? OR LOCATE(?,").append(NOMBRE).append(")>0)");
            valores.add(filtro.alumno());
            valores.add(filtro.alumno());
        }
        if (filtro.soloVencido()) sql.append(" AND c.FVEN<CURDATE()");
        sql.append(detallado ? " ORDER BY NOMBRE, c.MAT, c.FVEN, c.IDCPT" : " GROUP BY c.MAT ORDER BY NOMBRE, c.MAT");
        return leer(con, sql.toString(), valores.toArray());
    }

    private void imprimir() {
        if (filtroVista == null || resumen.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this, "No hay datos para imprimir.", "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }
        boolean porAlumno = pestanas.getSelectedIndex() == 0;
        DefaultTableModel datos = porAlumno ? resumen : detalle;
        String encabezado = (filtroVista.soloVencido() ? "Adeudos vencidos" : "Adeudos pendientes")
                + (filtroVista.cc().isEmpty() ? "" : " " + filtroVista.cc())
                + (filtroVista.ciclo().isEmpty() ? "" : " ciclo " + filtroVista.ciclo())
                + " al " + java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        VentanaImpresion.mostrar(this, "Alumnos con Adeudo", VentanaImpresion.deTabla(
                hojaImpresion(datos, porAlumno ? ANCHOS : ANCHOS_DETALLE), encabezado,
                "Alumnos: " + numAlumnos.getText() + "     Total: " + granTotal.getText() + "     Página {0}"), datos);
    }

    private void error(String mensaje, Exception ex) {
        JOptionPane.showMessageDialog(this, mensaje + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
    }
}
