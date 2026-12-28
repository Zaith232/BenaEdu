package com.mycompany.benaedu.views;

import com.mycompany.benaedu.db.ConDB;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Consulta e impresión de los recibos de tesralu que todavía no tienen factura (NFAC = 0). */
public class Recibos_Pendientes_Facturar extends JPanel {
    private static final String[] COLUMNAS = {"Compañía", "C. Costos", "Descripción", "Ciclo Escolar", "Matrícula",
        "Num Recibo", "Tipo", "Fec Recibo", "Moneda", "Importe MN"};
    private static final int[] ANCHOS = {70, 75, 280, 90, 95, 90, 50, 95, 65, 100};
    private static final String[] COLUMNAS_DETALLE = {"Matrícula", "Alumno", "Num Recibo", "Fec Recibo", "Concepto",
        "Descripción", "Moneda", "Importe MN"};
    private static final int[] ANCHOS_DETALLE = {80, 200, 80, 80, 70, 220, 60, 90};
    private static final String[] COLUMNAS_CONCEPTOS = {"Compañía", "C. Costos", "Ciclo Escolar", "Concepto",
        "Descripción", "Moneda", "Importe MN"};

    /** Criterios de la pantalla; los textos vacíos y fechas nulas no filtran. */
    record Filtro(String cia, String cc, String alumno, Date inicio, Date fin, boolean conInfFiscal) { }

    private final JComboBox<String> cia = new JComboBox<>();
    private final JComboBox<String> centro = new JComboBox<>();
    private final JTextField alumno = new JTextField(16);
    private final com.toedter.calendar.JDateChooser inicio = new com.toedter.calendar.JDateChooser();
    private final com.toedter.calendar.JDateChooser fin = new com.toedter.calendar.JDateChooser();
    private final JComboBox<String> formato = new JComboBox<>(new String[]{
        "01 RECIBOS PENDIENTES RESUMEN", "02 RECIBOS PENDIENTES DETALLADO"});
    private final JRadioButton conInfFiscal = new JRadioButton("Con Inf. Fiscal", true);
    private final JTextField granTotal = campoLectura("0.00", 12);
    private final DefaultTableModel modelo = crearModelo(COLUMNAS);
    private final JTable tabla = crearTabla(modelo, ANCHOS);
    /** Filtro de lo que está en pantalla, para que se imprima lo mismo que se ve. */
    private Filtro filtroVista;

    /** Construye el módulo y carga compañías y centros de costo. */
    public Recibos_Pendientes_Facturar() {
        super(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JButton filtrar = new JButton("Filtra Información");
        JPanel seleccion = new JPanel(new GridLayout(0, 1));
        seleccion.setBorder(BorderFactory.createTitledBorder("Datos de selección"));
        inicio.setDateFormatString("dd/MM/yyyy");
        fin.setDateFormatString("dd/MM/yyyy");
        inicio.setDate(java.sql.Date.valueOf(java.time.LocalDate.now().withDayOfMonth(1)));
        fin.setDate(new Date());
        alumno.setToolTipText("Matrícula completa o parte del nombre; vacío muestra todos");
        seleccion.add(fila(new JLabel("Compañía"), cia, new JLabel("C. Costos"), centro,
                new JLabel("Fecha Inicial"), inicio, new JLabel("Fecha Final"), fin));
        seleccion.add(fila(new JLabel("Matrícula o nombre"), alumno, filtrar));

        JRadioButton todos = new JRadioButton("Todos");
        ButtonGroup grupo = new ButtonGroup();
        grupo.add(conInfFiscal);
        grupo.add(todos);
        JPanel fiscal = fila(conInfFiscal, todos);
        fiscal.setBorder(BorderFactory.createTitledBorder("Inf. Fiscal"));
        JPanel panelFormato = fila(formato);
        panelFormato.setBorder(BorderFactory.createTitledBorder("Formato"));

        JPanel norte = new JPanel(new BorderLayout());
        norte.add(seleccion, BorderLayout.NORTH);
        norte.add(fila(panelFormato, fiscal), BorderLayout.CENTER);
        add(norte, BorderLayout.NORTH);

        JScrollPane lista = new JScrollPane(tabla);
        lista.setBorder(BorderFactory.createTitledBorder("Recibos Pendientes de Facturar"));
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.setToolTipText("Doble clic o Enter para ver el detalle del recibo");
        add(lista, BorderLayout.CENTER);

        JButton imprimir = new JButton("Imprimir");
        JButton salir = new JButton("Salir");
        JPanel sur = new JPanel(new BorderLayout());
        sur.add(fila(imprimir, salir), BorderLayout.WEST);
        sur.add(fila(new JLabel("Gran Total"), granTotal), BorderLayout.EAST);
        add(sur, BorderLayout.SOUTH);

        filtrar.addActionListener(e -> filtrar());
        alumno.addActionListener(e -> filtrar());
        imprimir.addActionListener(e -> imprimir());
        salir.addActionListener(e -> {
            removeAll();
            revalidate();
            repaint();
        });
        Action verDetalle = new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { mostrarDetalle(); }
        };
        tabla.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ENTER"), "verDetalle");
        tabla.getActionMap().put("verDetalle", verDetalle);
        tabla.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && tabla.rowAtPoint(e.getPoint()) >= 0) mostrarDetalle();
            }
        });
        cargarCatalogos();
        EstiloContenido.aplicar(this);
    }

    private void cargarCatalogos() {
        try (Connection con = conectar(); var st = con.createStatement()) {
            try (var rs = st.executeQuery("SELECT CIA FROM tmcias ORDER BY CIA")) {
                while (rs.next()) cia.addItem(rs.getString(1));
            }
            try (var rs = st.executeQuery("SELECT CVE FROM tgcc WHERE CVE IN ('12100','12200','12300','12400') ORDER BY CVE")) {
                while (rs.next()) centro.addItem(rs.getString(1));
            }
            cia.setSelectedItem("12");
        } catch (SQLException ex) {
            error("Error al cargar compañías y centros de costo: ", ex);
        }
    }

    private void filtrar() {
        Filtro filtro = new Filtro((String) cia.getSelectedItem(), (String) centro.getSelectedItem(),
                alumno.getText().trim(), inicio.getDate(), fin.getDate(), conInfFiscal.isSelected());
        modelo.setRowCount(0);
        granTotal.setText("0.00");
        filtroVista = null;
        try (Connection con = conectar()) {
            List<Object[]> recibos = consultar(con, filtro, false);
            recibos.forEach(modelo::addRow);
            granTotal.setText(importe(total(recibos)));
            filtroVista = filtro;
            if (recibos.isEmpty()) {
                JOptionPane.showMessageDialog(this, "No se encontraron recibos pendientes de facturar.",
                        "Información", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (SQLException ex) {
            error("Error al consultar recibos pendientes de facturar: ", ex);
        }
    }

    /**
     * Obtiene los recibos sin factura; cada renglón de tesralu es un concepto pagado del recibo.
     * Se excluyen los cancelados (MCAN) y los de tipo RP, que nunca se facturan.
     * @param con conexión abierta
     * @param filtro criterios de selección
     * @param detallado verdadero para un renglón por concepto en vez de uno por recibo
     * @return renglones en el orden de las columnas; el último valor es el importe
     * @throws SQLException si falla la consulta
     */
    static List<Object[]> consultar(Connection con, Filtro filtro, boolean detallado) throws SQLException {
        String fecha = "DATE_FORMAT(r.FREC,'%d/%m/%Y')";
        StringBuilder sql = new StringBuilder(detallado
                ? "SELECT r.MAT, r.NOMALU, r.NREC, " + fecha + ", r.NCPTO, r.DCPTO, r.CMON, r.IPAGMN "
                : "SELECT r.CIA, r.CC, (SELECT MAX(c.DES1) FROM tgcc c WHERE c.CIA=r.CIA AND c.CVE=r.CC), "
                + "r.CESC, r.MAT, r.NREC, r.TREC, " + fecha + ", r.CMON, SUM(r.IPAGMN) ");
        sql.append("FROM tesralu r WHERE COALESCE(r.NFAC,0)=0 AND COALESCE(r.MCAN,'')='' AND r.TREC='RO' "
                + "AND r.CIA=? AND r.CC=?");
        List<Object> valores = new ArrayList<>(List.of(filtro.cia(), filtro.cc()));
        if (!filtro.alumno().isEmpty()) {
            sql.append(" AND (r.MAT=? OR LOCATE(?,r.NOMALU)>0)");
            valores.add(filtro.alumno());
            valores.add(filtro.alumno());
        }
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd");
        if (filtro.inicio() != null) {
            sql.append(" AND r.FREC>=?");
            valores.add(iso.format(filtro.inicio()));
        }
        if (filtro.fin() != null) {
            sql.append(" AND r.FREC<=?");
            valores.add(iso.format(filtro.fin()));
        }
        if (filtro.conInfFiscal()) {
            sql.append(" AND EXISTS (SELECT 1 FROM tesalum a WHERE a.MAT=r.MAT "
                    + "AND TRIM(COALESCE(a.RFC,'')) NOT IN ('','XAXX010101000'))");
        }
        sql.append(detallado ? " ORDER BY r.FREC, r.NREC, r.IDCPT"
                : " GROUP BY r.CIA, r.CC, r.CESC, r.MAT, r.NREC, r.TREC, r.FREC, r.CMON ORDER BY r.FREC, r.NREC");
        return leer(con, sql.toString(), valores.toArray());
    }

    /** Conceptos pagados de un recibo; el folio se repite entre tipos RO y RP. */
    static List<Object[]> conceptos(Connection con, Object cia, Object cc, Object nrec, Object trec) throws SQLException {
        return leer(con, "SELECT CIA, CC, CESC, NCPTO, DCPTO, CMON, IPAGMN FROM tesralu "
                + "WHERE CIA=? AND CC=? AND NREC=? AND TREC=? AND COALESCE(MCAN,'')='' ORDER BY IDCPT", cia, cc, nrec, trec);
    }

    /** Importes por forma de pago: efectivo, cheques, depósito bancario, tarjetas, transferencia y total. */
    static Object[] formasPago(Connection con, Object cia, Object cc, Object nrec, Object trec) throws SQLException {
        return leer(con, "SELECT SUM(IF(FMAPAG='EF',IMPMN,0)), SUM(IF(FMAPAG='CH',IMPMN,0)), SUM(IF(FMAPAG='DB',IMPMN,0)), "
                + "SUM(IF(FMAPAG IN ('TC','TD'),IMPMN,0)), SUM(IF(FMAPAG='TE',IMPMN,0)), SUM(IMPMN) FROM tespalu "
                + "WHERE CIA=? AND CC=? AND NREC=? AND TREC=? AND COALESCE(MCAN,'')=''", cia, cc, nrec, trec).getFirst();
    }

    static List<Object[]> leer(Connection con, String sql, Object... valores) throws SQLException {
        try (var ps = con.prepareStatement(sql)) {
            for (int i = 0; i < valores.length; i++) ps.setObject(i + 1, valores[i]);
            try (var rs = ps.executeQuery()) {
                List<Object[]> filas = new ArrayList<>();
                while (rs.next()) {
                    Object[] fila = new Object[rs.getMetaData().getColumnCount()];
                    for (int i = 0; i < fila.length; i++) fila[i] = rs.getObject(i + 1);
                    filas.add(fila);
                }
                return filas;
            }
        }
    }

    private void mostrarDetalle() {
        int fila = tabla.getSelectedRow();
        if (fila < 0) return;
        Object matricula = modelo.getValueAt(fila, 4);
        Object[] recibo = {modelo.getValueAt(fila, 0), modelo.getValueAt(fila, 1), modelo.getValueAt(fila, 5), modelo.getValueAt(fila, 6)};
        DefaultTableModel modeloConceptos = crearModelo(COLUMNAS_CONCEPTOS);
        Object[] pagos;
        String nombre;
        try (Connection con = conectar()) {
            conceptos(con, recibo[0], recibo[1], recibo[2], recibo[3]).forEach(modeloConceptos::addRow);
            pagos = formasPago(con, recibo[0], recibo[1], recibo[2], recibo[3]);
            nombre = String.valueOf(leer(con, "SELECT MAX(NOMALU) FROM tesralu WHERE CIA=? AND CC=? AND NREC=? AND TREC=?",
                    recibo).getFirst()[0]);
        } catch (SQLException ex) {
            error("Error al consultar el detalle del recibo: ", ex);
            return;
        }

        JDialog dialogo = new JDialog(SwingUtilities.getWindowAncestor(this), "Detalle del Recibo",
                java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        JPanel datos = new JPanel(new GridLayout(0, 1));
        datos.add(fila(new JLabel("Matrícula"), campoLectura(matricula, 10), new JLabel(nombre)));
        JPanel panelRecibo = fila(new JLabel("Número"), campoLectura(recibo[2], 8), new JLabel("Tipo"), campoLectura(recibo[3], 3),
                new JLabel("Fecha"), campoLectura(modelo.getValueAt(fila, 7), 8),
                new JLabel("Importe"), campoLectura(importe(modelo.getValueAt(fila, 9)), 9));
        datos.add(panelRecibo);

        JScrollPane lista = new JScrollPane(crearTabla(modeloConceptos, new int[]{70, 75, 90, 75, 240, 65, 95}));
        lista.setBorder(BorderFactory.createTitledBorder("Conceptos Pagados"));
        lista.setPreferredSize(new java.awt.Dimension(740, 190));

        JPanel formas = new JPanel(new GridLayout(2, 6, 6, 2));
        formas.setBorder(BorderFactory.createTitledBorder("Formas de Pago"));
        for (String titulo : new String[]{"Efectivo", "Cheques", "Dep. Bancario", "Tarjetas", "T. Electrónica", "Total"}) {
            formas.add(new JLabel(titulo, SwingConstants.CENTER));
        }
        for (Object pago : pagos) formas.add(campoLectura(importe(pago), 8));
        JButton salir = new JButton("Salir");
        salir.addActionListener(e -> dialogo.dispose());
        JPanel sur = new JPanel(new BorderLayout(0, 8));
        sur.add(formas, BorderLayout.CENTER);
        JPanel botones = new JPanel(new FlowLayout());
        botones.add(salir);
        sur.add(botones, BorderLayout.SOUTH);

        JPanel contenido = new JPanel(new BorderLayout(8, 8));
        contenido.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        contenido.add(datos, BorderLayout.NORTH);
        contenido.add(lista, BorderLayout.CENTER);
        contenido.add(sur, BorderLayout.SOUTH);
        dialogo.setContentPane(contenido);
        dialogo.getRootPane().setDefaultButton(salir);
        dialogo.getRootPane().registerKeyboardAction(e -> dialogo.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        EstiloContenido.aplicar(dialogo);
        dialogo.pack();
        dialogo.setLocationRelativeTo(this);
        dialogo.setVisible(true);
    }

    private void imprimir() {
        if (filtroVista == null || modelo.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this, "No hay datos para imprimir.", "Advertencia", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            DefaultTableModel datos = modelo;
            int[] anchos = ANCHOS;
            if (formato.getSelectedIndex() == 1) {
                List<Object[]> filas;
                try (Connection con = conectar()) { filas = consultar(con, filtroVista, true); }
                datos = crearModelo(COLUMNAS_DETALLE);
                filas.forEach(datos::addRow);
                anchos = ANCHOS_DETALLE;
            }
            SimpleDateFormat dia = new SimpleDateFormat("dd/MM/yyyy");
            String periodo = (filtroVista.inicio() == null ? "" : " del " + dia.format(filtroVista.inicio()))
                    + (filtroVista.fin() == null ? "" : " al " + dia.format(filtroVista.fin()));
            VentanaImpresion.mostrar(this, "Recibos Pendientes de Facturar", VentanaImpresion.deTabla(hojaImpresion(datos, anchos),
                    "Recibos Pendientes de Facturar " + filtroVista.cc() + periodo,
                    "Gran Total: " + granTotal.getText() + "     Página {0}"), datos);
        } catch (SQLException ex) {
            error("Error al imprimir: ", ex);
        }
    }

    /** Tabla fuera de pantalla con tinta negra, para no imprimir los colores del tema oscuro. */
    static JTable hojaImpresion(DefaultTableModel datos, int[] anchos) {
        JTable hoja = crearTabla(datos, anchos);
        hoja.setBackground(Color.WHITE);
        hoja.setForeground(Color.BLACK);
        hoja.setGridColor(Color.LIGHT_GRAY);
        hoja.setShowGrid(true);
        hoja.getTableHeader().setBackground(Color.WHITE);
        hoja.getTableHeader().setForeground(Color.BLACK);
        hoja.setSize(hoja.getPreferredSize());
        hoja.doLayout();
        hoja.getTableHeader().setSize(hoja.getTableHeader().getPreferredSize());
        return hoja;
    }

    static DefaultTableModel crearModelo(String[] columnas) {
        return new DefaultTableModel(columnas, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    /** La última columna siempre es el importe. */
    static JTable crearTabla(DefaultTableModel datos, int[] anchos) {
        JTable nueva = new JTable(datos);
        for (int i = 0; i < anchos.length; i++) nueva.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        DefaultTableCellRenderer derecha = new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) { setText(importe(valor)); }
        };
        derecha.setHorizontalAlignment(SwingConstants.RIGHT);
        nueva.getColumnModel().getColumn(anchos.length - 1).setCellRenderer(derecha);
        return nueva;
    }

    static JPanel fila(java.awt.Component... componentes) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 3));
        for (var componente : componentes) panel.add(componente);
        return panel;
    }

    static JTextField campoLectura(Object valor, int columnas) {
        JTextField campo = new JTextField(String.valueOf(valor), columnas);
        campo.setEditable(false);
        campo.setHorizontalAlignment(SwingConstants.RIGHT);
        return campo;
    }

    static double total(List<Object[]> filas) {
        return filas.stream().mapToDouble(f -> f[f.length - 1] == null ? 0 : ((Number) f[f.length - 1]).doubleValue()).sum();
    }

    static String importe(Object valor) {
        return String.format(java.util.Locale.US, "%,.2f", valor == null ? 0.0 : ((Number) valor).doubleValue());
    }

    static Connection conectar() throws SQLException {
        Connection con = new ConDB().Conectar();
        if (con == null) throw new SQLException("No hay conexión con la base de datos.");
        return con;
    }

    private void error(String mensaje, Exception ex) {
        JOptionPane.showMessageDialog(this, mensaje + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
    }
}
