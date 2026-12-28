/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/GUIForms/JPanel.java to edit this template
 */
package com.mycompany.benaedu.views;

import java.math.RoundingMode;
import java.math.BigDecimal;
import com.mycompany.benaedu.Dashboard;
import com.mycompany.benaedu.db.ConDB;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.print.Printable;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/**
 * Registra cobros escolares y genera sus recibos de forma transaccional.
 *
 * @author b17za
 */
public class Cobranza_Escolar extends javax.swing.JPanel {
private String usuarioLogueado = "Admin";
    private double totalCobrado = 0.0;
    private String tipoReciboGenerado = "RO";
    private String seccionAlumno = "SEC";
    private String descripcionSeccion = "SECUNDARIA";
    /**
     * Creates new form Cobranza_Escolar
     */
    
    // Estructuras de soporte para la impresión de los comprobantes
    private static class ConceptoImpresion {
        String ncpto;
        String dcpto;
        double importe;
        double pagadoPrev;
        String fven;
        double desc;
        double pBeca;
        double pRec;
        double pago;
        double saldo;
    }
    
    private static class PagoImpresion {
        String formaPago;
        String banco;
        String referencia;
        String fecha;
        double importe;
    }

    private final List<ConceptoImpresion> listaConceptosCobrados = new ArrayList<>();
    private final List<PagoImpresion> listaPagosCobrados = new ArrayList<>();
    /** Marca, en la columna ID, un concepto capturado que aún no existe en tescalu. */
    static final String NUEVO = "NUEVO";
    /** Marca, en la columna ID, un concepto del plan de inscripción que aún no existe en tescalu. */
    static final String PLAN = "PLAN";
    /** Las primeras nueve columnas son las visibles en Adeudos; el resto detalla el cargo. */
    private static final String[] COLUMNAS_CONCEPTO = {"Concepto", "Descripción", "Importe", "Pagado", "Saldo", "ID",
        "F Venc", "Ciclo", "Tpo Cont", "C. Uni", "Cant", "% Beca", "Beca", "% Desc", "Desc", "% Rec", "Rec", "Tipo", "F Inicio", "Anualidad"};
    private String becaAlumno = "";
    private String tipoBecaAlumno = "";
    /** Alumno, compañía, centro y ciclo de los adeudos en pantalla; null si no hay ninguno cargado. */
    private String contextoCargado;

    /** Concepto del catálogo que puede capturarse en el cobro. */
    private record ConceptoCatalogo(String clave, String descripcion, String tipo, String tcont, double costo,
            boolean aplicaDescuento, boolean aplicaBeca, boolean aplicaRecargo) {
        @Override public String toString() { return clave + " - " + descripcion; }
    }

    /** Plan de inscripción disponible para el centro y ciclo del alumno. */
    private record PlanInscripcion(String clave, String descripcion) {
        @Override public String toString() { return clave + " - " + descripcion; }
    }
    public Cobranza_Escolar(String usuarioLogueado) {
        this(usuarioLogueado, true);
    }

    /** Permite verificar la pantalla sin consultar datos escolares. */
    Cobranza_Escolar(String usuarioLogueado, boolean consultarDatos) {
        if (usuarioLogueado != null && !usuarioLogueado.trim().isEmpty()) {
            this.usuarioLogueado = usuarioLogueado.trim();
        }
        initComponents();
        construirInterfazCobranza(consultarDatos);
        EstiloContenido.aplicar(this);
    }

    public Cobranza_Escolar() {
        this("Admin");
    }

    private String obtenerUsuarioActivo() {
        if (this.usuarioLogueado != null && !this.usuarioLogueado.equals("Admin")) {
            return this.usuarioLogueado;
        }
        java.awt.Window parentWindow = SwingUtilities.getWindowAncestor(this);
        if (parentWindow instanceof Dashboard dash) {
            return dash.getUsuarioCodigo();
        }
        return this.usuarioLogueado;
    }

    /**
     * Suma una columna monetaria aceptando valores numéricos o formateados.
     *
     * @param modelo modelo que contiene los importes
     * @param columna columna monetaria
     * @return suma de los importes
     */
    private static double sumarImportes(DefaultTableModel modelo, int columna) {
        double total = 0.0;
        for (int fila = 0; fila < modelo.getRowCount(); fila++) {
            Object valor = modelo.getValueAt(fila, columna);
            if (valor == null) continue;
            total += valor instanceof Number numero
                    ? numero.doubleValue()
                    : Double.parseDouble(valor.toString().replace(",", ""));
        }
        return total;
    }

    /**
     * Busca la colegiatura más antigua sin seleccionar que vence antes que el concepto indicado.
     *
     * @return su descripción y vencimiento, o null si el concepto puede cobrarse
     */
    static String colegiaturaAnteriorPendiente(DefaultTableModel pendientes, Object tipo, Object vencimiento) {
        if (vencimiento == null || !esColegiatura(tipo)) return null;
        String limite = vencimiento.toString();
        String anterior = null;
        for (int i = 0; i < pendientes.getRowCount(); i++) {
            Object vence = pendientes.getValueAt(i, 6);
            // FVEN llega como yyyy-MM-dd: el orden alfabético es el cronológico.
            if (vence != null && esColegiatura(pendientes.getValueAt(i, 17)) && importe(pendientes.getValueAt(i, 4)) > 0
                    && vence.toString().compareTo(limite) < 0) {
                limite = vence.toString();
                anterior = pendientes.getValueAt(i, 1) + " (vence " + limite + ")";
            }
        }
        return anterior;
    }

    private static boolean esColegiatura(Object tipo) {
        return tipo != null && "C".equalsIgnoreCase(tipo.toString().trim());
    }

    /** Avisa y devuelve true si falta pagar una colegiatura anterior al concepto de la fila. */
    private boolean faltaColegiaturaAnterior(DefaultTableModel pendientes, Object[] fila) {
        String anterior = colegiaturaAnteriorPendiente(pendientes, fila[17], fila[6]);
        if (anterior == null) return false;
        avisar("No se puede cobrar " + fila[1] + ".\nPrimero debe pagarse: " + anterior + ".");
        return true;
    }

    private void avisar(String mensaje) {
        JOptionPane.showMessageDialog(this, mensaje, "Atención", JOptionPane.WARNING_MESSAGE);
    }

    private static Object[] fila(DefaultTableModel modelo, int indice) {
        Object[] fila = new Object[modelo.getColumnCount()];
        for (int i = 0; i < fila.length; i++) fila[i] = modelo.getValueAt(indice, i);
        return fila;
    }

    /** Importe de una celda o campo; vacío equivale a cero. */
    static double importe(Object valor) {
        String texto = valor == null ? "" : valor.toString().trim().replace(",", "");
        return texto.isEmpty() ? 0.0 : Double.parseDouble(texto);
    }

    private static boolean esCargoNuevo(Object id) {
        return NUEVO.equals(id) || PLAN.equals(id);
    }

    /**
     * Calcula un cargo que todavía no está guardado. El recargo se aplica sobre el importe ya
     * descontado y se redondea a pesos, igual que en los cargos existentes.
     */
    static Object[] filaNueva(String marca, String clave, String descripcion, String tipo, String tcont,
            double costo, double cantidad, double beca, double descuento, double recargo,
            String inicio, String vence, String ciclo) {
        if (cantidad <= 0) throw new IllegalArgumentException("La cantidad debe ser mayor que cero.");
        if (recargo < 0 || recargo > 100) throw new IllegalArgumentException("El recargo debe estar entre 0 y 100%.");
        BigDecimal base = BigDecimal.valueOf(costo).multiply(BigDecimal.valueOf(cantidad)).setScale(2, RoundingMode.HALF_UP);
        var importes = com.mycompany.benaedu.services.ImportesCargoEscolar.calcular(base,
                BigDecimal.valueOf(descuento), BigDecimal.valueOf(beca));
        BigDecimal importeRecargo = importes.total().multiply(BigDecimal.valueOf(recargo))
                .movePointLeft(2).setScale(0, RoundingMode.HALF_UP);
        DecimalFormat df = new DecimalFormat("#,##0.00");
        String total = df.format(importes.total().add(importeRecargo));
        return new Object[]{clave, descripcion, total, "0.00", total, marca, vence, ciclo, tcont,
            df.format(costo), df.format(cantidad), df.format(beca), df.format(importes.descuentoBeca()),
            df.format(descuento), df.format(importes.descuentoPlan()), df.format(recargo),
            df.format(importeRecargo), tipo, inicio};
    }

    /** Indica si el alumno ya tiene inscripción o colegiaturas vigentes; clave vacía revisa cualquiera. */
    static boolean tieneCargoEscolar(Connection con, String cia, String ciclo, String matricula, String clave)
            throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM tescalu WHERE CIA=? AND CESC=? AND MAT=? "
                + "AND TCPTO IN ('C','I') AND COALESCE(MCAN,'')='' AND (?='' OR NCPTO=?) LIMIT 1")) {
            ps.setString(1, cia);
            ps.setString(2, ciclo);
            ps.setString(3, matricula);
            ps.setString(4, clave);
            ps.setString(5, clave);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Guarda como adeudo un concepto nuevo y devuelve su IDCPT. Requiere el bloqueo de folio. */
    static int insertarCargo(Connection con, Object[] fila, String cia, String cc, String secc, String matricula,
            String grado, String grupo, String cBeca, String tBeca, int cajero, String usuario) throws SQLException {
        int id;
        try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(MAX(IDCPT),0)+1 FROM tescalu");
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            id = rs.getInt(1);
        }
        boolean conBeca = importe(fila[11]) > 0;
        Object[] valores = {cia, cc, secc, fila[7], "12400".equals(cc) ? "S" : "A", matricula, secc, grado, grupo, id,
            fila[0], fila[17], fila[1], fila[8], importe(fila[9]), importe(fila[10]),
            importe(fila[9]) * importe(fila[10]), importe(fila[13]), importe(fila[14]), importe(fila[15]),
            importe(fila[16]), conBeca ? cBeca : "", conBeca ? tBeca : "", importe(fila[11]), importe(fila[12]),
            importe(fila[2]), fila[18], fila[6], importe(fila[2]), cajero, usuario};
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO tescalu (CIA,CC,SECC,CESC,PESC,MAT,TALU,GRADO,GRUPO,IDCPT,NCPTO,TCPTO,DCPTO,TCONT,"
                + "CUNIMN,CANT,IMPMN,PDSC,IDSCMN,PREC,IRECMN,CBECA,TBECA,PBEC,IBECMN,IMPTMN,FVINI,FVEN,IPENMN,NCAJ,USER,"
                + "CMON,TCAMB,TDSC,NADSC,MDSC,NAREC,MREC,NABEC,MBEC,FCON,IPAGMN,CUNIME,IMPME,IDSCME,IRECME,IBECME,"
                + "IMPTME,IPAGME,IPENME,RELPOL,RELPOC,MCAN,FEAC,HOAC) VALUES (" + "?,".repeat(valores.length)
                + "'MXP',1,'',0,'',0,'',0,'',NULL,0,0,0,0,0,0,0,0,0,0,0,'',CURDATE(),DATE_FORMAT(NOW(),'%r'))")) {
            for (int i = 0; i < valores.length; i++) ps.setObject(i + 1, valores[i]);
            ps.executeUpdate();
        }
        return id;
    }

    /**
     * Descuenta 10% del saldo ya becado de las colegiaturas indicadas. El descuento se redondea una
     * sola vez sobre la suma y se reparte, para que el total sea exactamente el 10%.
     */
    static void descontarAnualidad(DefaultTableModel modelo) {
        BigDecimal acumulado = BigDecimal.ZERO;
        BigDecimal repartido = BigDecimal.ZERO;
        DecimalFormat df = new DecimalFormat("#,##0.00");
        for (int i = 0; i < modelo.getRowCount(); i++) {
            if (!esColegiatura(modelo.getValueAt(i, 17))) continue;
            BigDecimal saldo = BigDecimal.valueOf(importe(modelo.getValueAt(i, 4)));
            acumulado = acumulado.add(saldo);
            BigDecimal descuento = acumulado.movePointLeft(1).setScale(0, RoundingMode.HALF_UP).subtract(repartido);
            repartido = repartido.add(descuento);
            String neto = df.format(saldo.subtract(descuento));
            modelo.setValueAt(neto, i, 2);
            modelo.setValueAt(neto, i, 4);
            modelo.setValueAt("10.00", i, 13);
            modelo.setValueAt(df.format(descuento), i, 14);
            modelo.setValueAt(df.format(descuento), i, 19);
        }
    }

    /** Copia de la fila con sus importes anteriores al descuento por anualidad. */
    static Object[] sinAnualidad(Object[] fila) {
        Object[] original = fila.clone();
        if (importe(fila[19]) > 0) {
            String saldo = new DecimalFormat("#,##0.00").format(importe(fila[4]) + importe(fila[19]));
            original[2] = saldo;
            original[4] = saldo;
            original[13] = "0.00";
            original[14] = "0.00";
            original[19] = null;
        }
        return original;
    }

    /** Colegiaturas vigentes por pagar del ciclo, o -1 si alguna ya tiene pagos. */
    static int colegiaturasSinPagar(Connection con, String cia, String ciclo, String matricula) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT COALESCE(SUM(IPENMN>0),0),COALESCE(SUM(IPAGMN>0),0) "
                + "FROM tescalu WHERE CIA=? AND CESC=? AND MAT=? AND TCPTO='C' AND COALESCE(MCAN,'')=''")) {
            ps.setString(1, cia);
            ps.setString(2, ciclo);
            ps.setString(3, matricula);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(2) > 0 ? -1 : rs.getInt(1);
            }
        }
    }

    /** Registra en el cargo el descuento por anualidad (motivo DPA del catálogo). */
    static void aplicarAnualidad(Connection con, String cia, String cc, String ciclo, String matricula, int id,
            double descuento, String usuario) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("UPDATE tescalu SET TDSC='M',PDSC=10,IDSCMN=?,NADSC=1,MDSC='DPA',"
                + "IMPTMN=IMPTMN-?,IPENMN=IPENMN-?,USER=?,FEAC=CURDATE(),HOAC=DATE_FORMAT(NOW(),'%r') "
                + "WHERE CIA=? AND CC=? AND CESC=? AND MAT=? AND IDCPT=? AND COALESCE(MCAN,'')='' "
                + "AND COALESCE(IPAGMN,0)=0 AND COALESCE(IDSCMN,0)=0 AND IPENMN=IMPTMN AND IPENMN>?")) {
            for (int i = 1; i <= 3; i++) ps.setDouble(i, descuento);
            ps.setString(4, usuario);
            ps.setString(5, cia);
            ps.setString(6, cc);
            ps.setString(7, ciclo);
            ps.setString(8, matricula);
            ps.setInt(9, id);
            ps.setDouble(10, descuento);
            if (ps.executeUpdate() != 1)
                throw new SQLException("Una colegiatura cambió y no admite la anualidad. Vuelve a seleccionar al alumno.");
        }
    }

    /** Devuelve su importe normal a una colegiatura sin pagos que tenía descuento por anualidad. */
    static void quitarAnualidad(Connection con, String cia, String cc, String ciclo, String matricula, int id)
            throws SQLException {
        // MySQL asigna de izquierda a derecha: IDSCMN se limpia después de usarlo.
        try (PreparedStatement ps = con.prepareStatement("UPDATE tescalu SET IMPTMN=IMPTMN+IDSCMN,IPENMN=IMPTMN,"
                + "IDSCMN=0,PDSC=0,TDSC='',NADSC=0,MDSC='' "
                + "WHERE CIA=? AND CC=? AND CESC=? AND MAT=? AND IDCPT=? AND MDSC='DPA' AND COALESCE(IPAGMN,0)=0")) {
            ps.setString(1, cia);
            ps.setString(2, cc);
            ps.setString(3, ciclo);
            ps.setString(4, matricula);
            ps.setInt(5, id);
            ps.executeUpdate();
        }
    }

    /** Retira un cargo recién insertado cuyo cobro falló, salvo que ya figure en un recibo. */
    static boolean retirarCargo(Connection con, String cia, String matricula, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("DELETE FROM tescalu WHERE CIA=? AND MAT=? AND IDCPT=? "
                + "AND IPAGMN=0 AND NOT EXISTS (SELECT 1 FROM tesralu r WHERE r.CIA=? AND r.MAT=? AND r.IDCPT=?)")) {
            for (int i = 0; i < 2; i++) {
                ps.setString(i * 3 + 1, cia);
                ps.setString(i * 3 + 2, matricula);
                ps.setInt(i * 3 + 3, id);
            }
            return ps.executeUpdate() == 1;
        }
    }

    /** Etiqueta visible de las cuatro secciones escolares admitidas. */
    static String formatoSeccion(String cc) {
        return switch (cc == null ? "" : cc) {
            case "12100" -> "PRES";
            case "12200" -> "PRIM";
            case "12300" -> "SEC";
            case "12400" -> "BACH";
            default -> "";
        };
    }

    private void construirInterfazCobranza(boolean consultarDatos) {
        this.removeAll();
        this.setLayout(null);
        this.setBackground(new Color(255, 255, 255));

        // --- BUSCADOR FLOTANTE ---
        class BuscadorFlotante {
            void configurar(JTextField txtClave, JTextField txtDesc, JButton boton, Object[][] datos, String[] columnas, int[] anchos, java.util.function.Consumer<Object[]> onSelect) {
                Runnable mostrarPopup = () -> {
                    JPopupMenu popup = new JPopupMenu();
                    popup.setFocusable(false);
                    DefaultTableModel mod = new DefaultTableModel(datos, columnas) {
                        @Override public boolean isCellEditable(int r, int c) { return false; }
                    };
                    JTable tabla = new JTable(mod);
                    tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
                    for (int i = 0; i < anchos.length; i++) {
                        tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
                    }

                    TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(mod);
                    tabla.setRowSorter(sorter);

                    tabla.addMouseListener(new java.awt.event.MouseAdapter() {
                        @Override
                        public void mouseReleased(java.awt.event.MouseEvent me) {
                            int viewRow = tabla.getSelectedRow();
                            if (viewRow != -1) {
                                int modelRow = tabla.convertRowIndexToModel(viewRow);
                                txtClave.setText(mod.getValueAt(modelRow, 0).toString());
                                if (txtDesc != null && mod.getColumnCount() >= 2) {
                                    txtDesc.setText(mod.getValueAt(modelRow, 1).toString());
                                }
                                if (onSelect != null) {
                                    Object[] rowData = new Object[mod.getColumnCount()];
                                    for (int i = 0; i < mod.getColumnCount(); i++) {
                                        rowData[i] = mod.getValueAt(modelRow, i);
                                    }
                                    onSelect.accept(rowData);
                                }
                                popup.setVisible(false);
                            }
                        }
                    });

                    int widthTotal = 0;
                    for (int w : anchos) widthTotal += w;
                    JScrollPane scroll = new JScrollPane(tabla);
                    scroll.setPreferredSize(new java.awt.Dimension(widthTotal + 20, 150));
                    popup.add(scroll);

                    String texto = txtClave.getText().trim();
                    if (!texto.isEmpty()) {
                        sorter.setRowFilter(javax.swing.RowFilter.regexFilter("(?i)" + texto));
                    }
                    popup.show(txtClave, 0, txtClave.getHeight());
                    txtClave.requestFocus();
                };

                boton.addActionListener(e -> {
                    txtClave.setText("");
                    mostrarPopup.run();
                });
                txtClave.addKeyListener(new java.awt.event.KeyAdapter() {
                    @Override
                    public void keyReleased(java.awt.event.KeyEvent e) {
                        int c = e.getKeyCode();
                        if (c == 27 || c == 10 || c == 38 || c == 40 || c == 37 || c == 39 || c == 9) return;
                        mostrarPopup.run();
                    }
                });
            }
        }
        BuscadorFlotante buscador = new BuscadorFlotante();

        java.util.function.BiFunction<String, Integer, Object[][]> cargarDatosMultiple = (query, numCols) -> {
            if (!consultarDatos) return new Object[0][0];
            List<Object[]> lista = new ArrayList<>();
            try (Connection con = new ConDB().Conectar()) {
                if (con != null) {
                    PreparedStatement ps = con.prepareStatement(query);
                    ResultSet rs = ps.executeQuery();
                    while (rs.next()) {
                        Object[] row = new Object[numCols];
                        for (int i = 0; i < numCols; i++) row[i] = rs.getString(i + 1);
                        lista.add(row);
                    }
                    rs.close(); ps.close();
                }
            } catch (Exception ignored) {}
            return lista.toArray(new Object[0][0]);
        };

        Object[][] dCia = cargarDatosMultiple.apply("SELECT CIA,NCIA FROM tmcias ORDER BY CIA", 2);
        Object[][] dMatricula = cargarDatosMultiple.apply(
                "SELECT MAT,MAX(APATE),MAX(AMATE),MAX(NOMA) FROM tesalum " +
                "GROUP BY MAT ORDER BY MAT", 4);
        Object[][] dCiclo = cargarDatosMultiple.apply(
                "SELECT CESC,MAX(CDSC) AS CDSC FROM tescesc GROUP BY CESC ORDER BY CESC DESC", 2);
        Object[][] dMoneda = cargarDatosMultiple.apply("SELECT CVE, DES FROM tmclas WHERE TBL = 'TMON' ORDER BY CVE", 2);
        Object[][] dFormaPago = cargarDatosMultiple.apply("SELECT CVE, DES FROM tmclas WHERE TBL = 'IPAG' ORDER BY CVE", 2);
        Object[][] dBanco = cargarDatosMultiple.apply("SELECT CVE, DES FROM tmclas WHERE TBL = 'BCOS' ORDER BY CVE", 2);

        // --- 1. SECCIÓN SUPERIOR (Datos del Alumno) ---
        JPanel pnlTop = new JPanel(null);
        pnlTop.setBackground(Color.WHITE);
        pnlTop.setBorder(BorderFactory.createEtchedBorder());
        pnlTop.setBounds(10, 10, 885, 90);

        pnlTop.add(new JLabel("Compañía")).setBounds(15, 15, 70, 25);
        JComboBox<String> cmbCia = new JComboBox<>();
        for (Object[] r : dCia) cmbCia.addItem(r[0] != null ? r[0].toString() : "");
        cmbCia.setBounds(85, 15, 60, 25);
        pnlTop.add(cmbCia);

        pnlTop.add(new JLabel("C. Costos")).setBounds(160, 15, 70, 25);
        JComboBox<String> cmbCC = new JComboBox<>(new String[]{"12100", "12200", "12300", "12400"});
        cmbCC.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list,
                    Object value, int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list,
                        value == null ? "" : value + " - " + formatoSeccion(value.toString()),
                        index, selected, focus);
            }
        });
        cmbCC.setToolTipText("12100 PRES · 12200 PRIM · 12300 SEC · 12400 BACH");
        cmbCC.setBounds(220, 15, 110, 25);
        pnlTop.add(cmbCC);

        pnlTop.add(new JLabel("Ciclo Escolar")).setBounds(330, 15, 80, 25);
        JTextField txtCiclo = new JTextField();
        if (dCiclo.length > 0 && dCiclo[0][0] != null) {
            txtCiclo.setText(dCiclo[0][0].toString());
        }
        txtCiclo.setBounds(415, 15, 60, 25);
        JButton btnCiclo = new JButton("▼");
        btnCiclo.setFont(new Font("SansSerif", Font.PLAIN, 10));
        btnCiclo.setMargin(new java.awt.Insets(0, 0, 0, 0));
        btnCiclo.setBounds(475, 15, 20, 25);
        buscador.configurar(txtCiclo, null, btnCiclo, dCiclo, new String[]{"Clave", "Descripción"}, new int[]{60, 150}, null);
        pnlTop.add(txtCiclo);
        pnlTop.add(btnCiclo);

        pnlTop.add(new JLabel("Fecha Recibo")).setBounds(510, 15, 80, 25);
        com.toedter.calendar.JDateChooser txtFecRecibo = new com.toedter.calendar.JDateChooser();
        txtFecRecibo.setDateFormatString("dd/MM/yyyy");
        txtFecRecibo.setDate(new Date());
        txtFecRecibo.setBounds(595, 15, 110, 25);
        pnlTop.add(txtFecRecibo);

        pnlTop.add(new JLabel("Grado")).setBounds(330, 45, 50, 25);
        JTextField txtGrado = new JTextField();
        txtGrado.setBounds(385, 45, 50, 25);
        txtGrado.setEditable(false);
        pnlTop.add(txtGrado);

        pnlTop.add(new JLabel("Grupo")).setBounds(510, 45, 50, 25);
        JTextField txtGrupo = new JTextField();
        txtGrupo.setBounds(565, 45, 50, 25);
        txtGrupo.setEditable(false);
        pnlTop.add(txtGrupo);

        // Beca
        JRadioButton rbBecaNo = new JRadioButton("No", true);
        rbBecaNo.setBounds(10, 20, 50, 25);
        rbBecaNo.setEnabled(false);
        JRadioButton rbBecaSi = new JRadioButton("Beca");
        rbBecaSi.setBounds(60, 20, 60, 25);
        rbBecaSi.setEnabled(false);
        JRadioButton rbBecaConv = new JRadioButton("Convenio");
        rbBecaConv.setBounds(120, 20, 75, 25);
        rbBecaConv.setEnabled(false);
        ButtonGroup bgBeca = new ButtonGroup();
        bgBeca.add(rbBecaNo);
        bgBeca.add(rbBecaSi);
        bgBeca.add(rbBecaConv);

        JTextField txtCodBeca = new JTextField();
        txtCodBeca.setBounds(10, 20, 175, 25);
        txtCodBeca.setEditable(false);

        // Modelos de Conceptos
        DefaultTableModel modAdeudos = new DefaultTableModel(COLUMNAS_CONCEPTO, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tblAdeudos = new JTable(modAdeudos);
        for (int i = COLUMNAS_CONCEPTO.length - 1; i >= 9; i--)
            tblAdeudos.removeColumn(tblAdeudos.getColumnModel().getColumn(i));

        DefaultTableModel modAPagar = new DefaultTableModel(COLUMNAS_CONCEPTO, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tblAPagar = new JTable(modAPagar);
        tblAPagar.setName("conceptosAPagar");
        tblAPagar.removeColumn(tblAPagar.getColumnModel().getColumn(19));
        // Orden del sistema anterior: el detalle del importe va antes de los totales.
        for (int i = 9; i <= 16; i++) tblAPagar.moveColumn(i, i - 7);
        tblAPagar.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int i = 0; i < tblAPagar.getColumnCount(); i++)
            tblAPagar.getColumnModel().getColumn(i).setPreferredWidth(i == 0 ? 85 : i == 1 ? 170 : i < 10 ? 60 : 80);

        JTextField txtTotalAdeudo = new JTextField("0.00");
        txtTotalAdeudo.setBounds(740, 315, 100, 25);
        txtTotalAdeudo.setEditable(false);
        txtTotalAdeudo.setHorizontalAlignment(JTextField.RIGHT);

        JTextField txtTotalPagarTab1 = new JTextField("0.00");
        txtTotalPagarTab1.setBounds(740, 315, 100, 25);
        txtTotalPagarTab1.setEditable(false);
        txtTotalPagarTab1.setHorizontalAlignment(JTextField.RIGHT);

        JTextField txtTotalPagarTab2 = new JTextField("0.00");
        txtTotalPagarTab2.setBounds(740, 20, 100, 25);
        txtTotalPagarTab2.setEditable(false);
        txtTotalPagarTab2.setHorizontalAlignment(JTextField.RIGHT);

        // Tabla de Instrumentos de Pago
        DefaultTableModel modInstr = new DefaultTableModel(new Object[][]{}, new String[]{"IPago", "Descripción", "CBanco", "Banco", "CtaPag", "Referencia", "Fecha", "Importe"});
        JTable tblInstr = new JTable(modInstr);

        JTextField txtTotalInstr = new JTextField("0.00");
        txtTotalInstr.setBounds(550, 300, 100, 25);
        txtTotalInstr.setEditable(false);
        txtTotalInstr.setHorizontalAlignment(JTextField.RIGHT);

        JTextField txtSaldoInstr = new JTextField("0.00");
        txtSaldoInstr.setBounds(550, 330, 100, 25);
        txtSaldoInstr.setEditable(false);
        txtSaldoInstr.setHorizontalAlignment(JTextField.RIGHT);

        JTextField[] txtSumas = new JTextField[3];
        for (int i = 0; i < txtSumas.length; i++) {
            txtSumas[i] = new JTextField("0.00");
            txtSumas[i].setEditable(false);
            txtSumas[i].setHorizontalAlignment(JTextField.RIGHT);
        }
        Runnable actualizarTotales = () -> {
            DecimalFormat df = new DecimalFormat("#,##0.00");
            String total = df.format(sumarImportes(modAPagar, 4));
            txtTotalPagarTab1.setText(total);
            txtTotalPagarTab2.setText(total);
            txtTotalAdeudo.setText(df.format(sumarImportes(modAdeudos, 4) + sumarImportes(modAPagar, 4)));
            for (int i = 0; i < txtSumas.length; i++) txtSumas[i].setText(df.format(sumarImportes(modAPagar, 12 + 2 * i)));
        };

        JRadioButton rbOtros = new JRadioButton("Otros", true);
        JRadioButton rbInscripcion = new JRadioButton("Inscripción");
        JComboBox<PlanInscripcion> cmbPlan = new JComboBox<>();
        JComboBox<ConceptoCatalogo> cmbConcepto = new JComboBox<>();
        JCheckBox chkAnualidad = new JCheckBox("Anualidad -10%");
        chkAnualidad.setToolTipText("Descuenta 10% al pagar juntas todas las colegiaturas del ciclo, con o sin beca");
        Runnable desmarcarAnualidad = () -> {
            chkAnualidad.setSelected(false);
            for (int i = 0; i < modAPagar.getRowCount(); i++) {
                Object[] original = sinAnualidad(fila(modAPagar, i));
                for (int j = 0; j < original.length; j++) modAPagar.setValueAt(original[j], i, j);
            }
            actualizarTotales.run();
        };
        Runnable limpiarAlumno = () -> {
            chkAnualidad.setSelected(false);
            contextoCargado = null;
            becaAlumno = "";
            tipoBecaAlumno = "";
            modAdeudos.setRowCount(0);
            modAPagar.setRowCount(0);
            modInstr.setRowCount(0);
            rbOtros.setSelected(true);
            cmbPlan.setEnabled(false);
            cmbPlan.removeAllItems();
            cmbConcepto.removeAllItems();
            actualizarTotales.run();
        };

        // Buscador de Alumno / Matrícula
        pnlTop.add(new JLabel("Matrícula")).setBounds(15, 45, 70, 25);
        JTextField txtMat = new JTextField();
        txtMat.setBounds(85, 45, 90, 25);
        JButton btnMat = new JButton("▼");
        btnMat.setFont(new Font("SansSerif", Font.PLAIN, 10));
        btnMat.setMargin(new java.awt.Insets(0, 0, 0, 0));
        btnMat.setBounds(175, 45, 20, 25);
        JTextField txtNombreAlum = new JTextField();
        txtNombreAlum.setBounds(200, 45, 120, 25);
        txtNombreAlum.setEditable(false);
        txtNombreAlum.setBackground(new Color(240, 240, 240));
        java.util.function.Supplier<String> contextoActual = () -> txtMat.getText().trim() + "|"
                + cmbCia.getSelectedItem() + "|" + cmbCC.getSelectedItem() + "|" + txtCiclo.getText().trim();

        java.util.function.Consumer<Object[]> onMatSelect = (rowData) -> {
            String matriculaSel = rowData[0].toString();
            String paterno = rowData[1] != null ? rowData[1].toString() : "";
            String materno = rowData[2] != null ? rowData[2].toString() : "";
            String nombre = rowData[3] != null ? rowData[3].toString() : "";
            txtNombreAlum.setText((paterno + " " + materno + " " + nombre).trim());

            totalCobrado = 0.0;
            limpiarAlumno.run();

            try (Connection con = new ConDB().Conectar()) {
                if (con != null) {
                    String ciaSeleccionada = cmbCia.getSelectedItem() != null
                            ? cmbCia.getSelectedItem().toString() : "";
                    String sqlAxce = "SELECT a.GRADO,a.GRUPO,a.CBECA,a.TBECA,a.CC,a.CESC,a.SECC,g.DES1 AS DESC_CC " +
                                     "FROM tesaxce a " +
                                     "LEFT JOIN tgcc g ON a.CC = g.CVE " +
                                     "WHERE a.CIA=? AND a.CESC=? AND a.MAT=? " +
                                     "AND COALESCE(NULLIF(TRIM(a.SITALU),''),'CUR')='CUR' " +
                                     "ORDER BY a.FEAC DESC,a.HOAC DESC LIMIT 1";
                    PreparedStatement ps = con.prepareStatement(sqlAxce);
                    ps.setString(1, ciaSeleccionada);
                    ps.setString(2, txtCiclo.getText().trim());
                    ps.setString(3, matriculaSel);
                    ResultSet rs = ps.executeQuery();
                    if (!rs.next()) {
                        JOptionPane.showMessageDialog(this,
                                "El alumno no tiene una inscripción activa en el ciclo seleccionado.",
                                "Atención", JOptionPane.WARNING_MESSAGE);
                        rs.close();
                        ps.close();
                        return;
                    } else {
                        txtGrado.setText(rs.getString("GRADO"));
                        txtGrupo.setText(rs.getString("GRUPO"));
                        if (formatoSeccion(rs.getString("CC")).isEmpty()) {
                            throw new SQLException("La inscripción no pertenece a una sección escolar permitida.");
                        }
                        seccionAlumno = rs.getString("SECC") != null ? rs.getString("SECC") : formatoSeccion(rs.getString("CC"));
                        descripcionSeccion = rs.getString("DESC_CC") != null ? rs.getString("DESC_CC") : "SECUNDARIA";

                        if (rs.getString("CC") != null) cmbCC.setSelectedItem(rs.getString("CC"));
                        String cBeca = rs.getString("CBECA");
                        String tBeca = rs.getString("TBECA");
                        if (cBeca != null && !cBeca.trim().isEmpty()) {
                            becaAlumno = cBeca.trim();
                            tipoBecaAlumno = tBeca != null ? tBeca.trim() : "";
                            txtCodBeca.setText(cBeca);
                            if ("C".equalsIgnoreCase(tBeca)) rbBecaConv.setSelected(true);
                            else rbBecaSi.setSelected(true);
                        } else {
                            txtCodBeca.setText("");
                            rbBecaNo.setSelected(true);
                        }
                    }
                    rs.close(); ps.close();

                    String sqlCalu = "SELECT NCPTO,DCPTO,IMPTMN,IPAGMN,IPENMN,IDCPT,FVEN,CESC,TCONT,TCPTO,CUNIMN,CANT," +
                                     "PBEC,IBECMN,PDSC,IDSCMN,PREC,IRECMN,FVINI " +
                                     "FROM tescalu WHERE CIA=? AND CC=? AND CESC=? AND MAT=? " +
                                     "AND IPENMN>0 AND COALESCE(MCAN,'')='' ORDER BY FVEN,IDCPT";
                    PreparedStatement psCalu = con.prepareStatement(sqlCalu);
                    psCalu.setString(1, ciaSeleccionada);
                    psCalu.setString(2, cmbCC.getSelectedItem().toString());
                    psCalu.setString(3, txtCiclo.getText().trim());
                    psCalu.setString(4, matriculaSel);
                    ResultSet rsCalu = psCalu.executeQuery();

                    DecimalFormat df = new DecimalFormat("#,##0.00");

                    while (rsCalu.next()) {
                        Object[] fila = new Object[COLUMNAS_CONCEPTO.length];
                        fila[0] = rsCalu.getString("NCPTO");
                        fila[1] = rsCalu.getString("DCPTO");
                        fila[2] = df.format(rsCalu.getDouble("IMPTMN"));
                        fila[3] = df.format(rsCalu.getDouble("IPAGMN"));
                        fila[4] = df.format(rsCalu.getDouble("IPENMN"));
                        fila[5] = rsCalu.getString("IDCPT");
                        fila[6] = rsCalu.getString("FVEN");
                        fila[7] = rsCalu.getString("CESC");
                        fila[8] = rsCalu.getString("TCONT");
                        String[] detalle = {"CUNIMN", "CANT", "PBEC", "IBECMN", "PDSC", "IDSCMN", "PREC", "IRECMN"};
                        for (int i = 0; i < detalle.length; i++) fila[9 + i] = df.format(rsCalu.getDouble(detalle[i]));
                        fila[17] = rsCalu.getString("TCPTO");
                        fila[18] = rsCalu.getString("FVINI");
                        modAdeudos.addRow(fila);
                    }
                    actualizarTotales.run();
                    rsCalu.close(); psCalu.close();

                    // Saldo a favor y condonación no son cargos que se puedan cobrar.
                    try (PreparedStatement psCpt = con.prepareStatement("SELECT NCPTO,DCPTO,TCPTO,TCONT,CUNI,APLDSC,APLBEC,APLREC "
                            + "FROM tescpto WHERE CIA=? AND CC=? AND COALESCE(TCPTO,'') NOT IN ('S','D') ORDER BY NCPTO")) {
                        psCpt.setString(1, ciaSeleccionada);
                        psCpt.setString(2, cmbCC.getSelectedItem().toString());
                        try (ResultSet rsCpt = psCpt.executeQuery()) {
                            while (rsCpt.next()) cmbConcepto.addItem(new ConceptoCatalogo(rsCpt.getString("NCPTO"),
                                    rsCpt.getString("DCPTO"), rsCpt.getString("TCPTO"),
                                    "P".equalsIgnoreCase(rsCpt.getString("TCONT")) ? "P" : "O", rsCpt.getDouble("CUNI"),
                                    "S".equalsIgnoreCase(rsCpt.getString("APLDSC")), "S".equalsIgnoreCase(rsCpt.getString("APLBEC")),
                                    "S".equalsIgnoreCase(rsCpt.getString("APLREC"))));
                        }
                    }
                    cmbConcepto.setSelectedIndex(-1);
                    try (PreparedStatement psPlan = con.prepareStatement("SELECT d.CGPO,COALESCE(MAX(h.DGPO),'') FROM tesgpde d "
                            + "LEFT JOIN tesgpge h ON h.CIA=d.CIA AND h.CC=d.CC AND h.CESC=d.CESC AND h.TGPO=d.TGPO AND h.CGPO=d.CGPO "
                            + "WHERE d.CIA=? AND d.CC=? AND d.CESC=? AND d.TGPO='I' GROUP BY d.CGPO ORDER BY d.CGPO")) {
                        psPlan.setString(1, ciaSeleccionada);
                        psPlan.setString(2, cmbCC.getSelectedItem().toString());
                        psPlan.setString(3, txtCiclo.getText().trim());
                        try (ResultSet rsPlan = psPlan.executeQuery()) {
                            while (rsPlan.next()) cmbPlan.addItem(new PlanInscripcion(rsPlan.getString(1), rsPlan.getString(2)));
                        }
                    }
                    cmbPlan.setSelectedIndex(-1);
                    contextoCargado = contextoActual.get();
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Error al cargar adeudos: " + ex.getMessage());
            }
        };

        buscador.configurar(txtMat, null, btnMat, dMatricula, new String[]{"Matrícula", "Paterno", "Materno", "Nombre"}, new int[]{80, 120, 120, 150}, onMatSelect);
        pnlTop.add(txtMat);
        pnlTop.add(btnMat);
        pnlTop.add(txtNombreAlum);

        this.add(pnlTop);

        // --- 2. PESTAÑAS PRINCIPALES ---
        JTabbedPane pestanas = new JTabbedPane();
        pestanas.setBounds(10, 110, 885, 500);

        // Interacción Doble Clic para Pasar a Pagar
        tblAdeudos.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (evt.getClickCount() == 2) {
                    int row = tblAdeudos.getSelectedRow();
                    if (row == -1) return;
                    Object[] fila = fila(modAdeudos, row);
                    if (importe(fila[4]) <= 0) {
                        avisar(fila[1] + " no tiene importe por cobrar.");
                    } else if (!faltaColegiaturaAnterior(modAdeudos, fila)) {
                        modAPagar.addRow(fila);
                        modAdeudos.removeRow(row);
                        actualizarTotales.run();
                    }
                }
            }
        });

        tblAPagar.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (evt.getClickCount() == 2) {
                    int row = tblAPagar.getSelectedRow();
                    if (row == -1) return;
                    if (chkAnualidad.isSelected() && esColegiatura(modAPagar.getValueAt(row, 17))) {
                        desmarcarAnualidad.run();
                        avisar("Se quitó el descuento por anualidad: solo aplica al pagar todas las colegiaturas.");
                    }
                    // Lo capturado a mano no es un adeudo: al quitarlo solo se descarta.
                    if (!NUEVO.equals(modAPagar.getValueAt(row, 5))) modAdeudos.addRow(fila(modAPagar, row));
                    modAPagar.removeRow(row);
                    actualizarTotales.run();
                }
            }
        });

        // ------------------------------------------
        // TAB 1: REGISTRO CONCEPTOS
        // ------------------------------------------
        JPanel pnlConceptos = new JPanel(null);
        pnlConceptos.setBackground(Color.WHITE);

        JTabbedPane subTabAdeudos = new JTabbedPane();
        subTabAdeudos.setBounds(10, 70, 860, 390);

        JPanel pnlPrograma = new JPanel(null);
        pnlPrograma.setBorder(BorderFactory.createTitledBorder("Programa Pagos"));
        pnlPrograma.setBounds(10, 5, 350, 60);
        ButtonGroup bgPrograma = new ButtonGroup();
        bgPrograma.add(rbOtros);
        bgPrograma.add(rbInscripcion);
        rbOtros.setBounds(10, 22, 65, 25);
        rbInscripcion.setBounds(75, 22, 95, 25);
        cmbPlan.setBounds(170, 22, 170, 25);
        cmbPlan.setEnabled(false);
        cmbPlan.setName("planInscripcion");
        pnlPrograma.add(rbOtros);
        pnlPrograma.add(rbInscripcion);
        pnlPrograma.add(cmbPlan);
        pnlConceptos.add(pnlPrograma);

        JPanel pnlBeca = new JPanel(null);
        pnlBeca.setBorder(BorderFactory.createTitledBorder("Aplica Beca/Convenio"));
        pnlBeca.setBounds(365, 5, 315, 60);
        rbBecaNo.setBounds(10, 22, 45, 25);
        rbBecaSi.setBounds(55, 22, 60, 25);
        rbBecaConv.setBounds(115, 22, 90, 25);
        txtCodBeca.setBounds(210, 22, 95, 25);
        txtCodBeca.setToolTipText("La beca o convenio se asigna en el Catálogo de Alumnos");
        pnlBeca.add(rbBecaNo);
        pnlBeca.add(rbBecaSi);
        pnlBeca.add(rbBecaConv);
        pnlBeca.add(txtCodBeca);
        pnlConceptos.add(pnlBeca);

        // Los recibos se guardan siempre en pesos; se muestra para que el cajero lo confirme.
        JPanel pnlMoneda = new JPanel(null);
        pnlMoneda.setBorder(BorderFactory.createTitledBorder("Moneda / Tipo Cambio"));
        pnlMoneda.setBounds(685, 5, 185, 60);
        JTextField txtMoneda = new JTextField("MXP");
        txtMoneda.setEditable(false);
        txtMoneda.setBounds(10, 22, 60, 25);
        JTextField txtTipoCambio = new JTextField("1.0000");
        txtTipoCambio.setEditable(false);
        txtTipoCambio.setHorizontalAlignment(JTextField.RIGHT);
        txtTipoCambio.setBounds(80, 22, 95, 25);
        pnlMoneda.add(txtMoneda);
        pnlMoneda.add(txtTipoCambio);
        pnlConceptos.add(pnlMoneda);

        Runnable quitarPlan = () -> {
            desmarcarAnualidad.run();
            for (DefaultTableModel modelo : List.of(modAdeudos, modAPagar))
                for (int i = modelo.getRowCount() - 1; i >= 0; i--)
                    if (PLAN.equals(modelo.getValueAt(i, 5))) modelo.removeRow(i);
            actualizarTotales.run();
        };
        rbOtros.addActionListener(e -> {
            cmbPlan.setEnabled(false);
            cmbPlan.setSelectedIndex(-1);
            quitarPlan.run();
        });
        rbInscripcion.addActionListener(e -> {
            String motivo = null;
            if (contextoCargado == null || !contextoCargado.equals(contextoActual.get())) {
                motivo = "Primero selecciona al alumno.";
            } else {
                try (Connection con = new ConDB().Conectar()) {
                    if (con == null) motivo = "No hay conexión con la base de datos.";
                    else if (tieneCargoEscolar(con, cmbCia.getSelectedItem().toString(), txtCiclo.getText().trim(),
                            txtMat.getText().trim(), ""))
                        motivo = "El alumno ya tiene su inscripción y colegiaturas de este ciclo.\nCóbralas desde Adeudos.";
                } catch (Exception ex) {
                    motivo = "Error al revisar los cargos: " + ex.getMessage();
                }
            }
            cmbPlan.setEnabled(motivo == null);
            if (motivo != null) {
                rbOtros.setSelected(true);
                avisar(motivo);
            }
        });
        cmbPlan.addActionListener(e -> {
            if (!cmbPlan.isEnabled() || !(cmbPlan.getSelectedItem() instanceof PlanInscripcion plan)) return;
            quitarPlan.run();
            try (Connection con = new ConDB().Conectar()) {
                if (con == null) return;
                double beca = Catalogo_Alumnos.porcentajeBeca(con, becaAlumno, "C");
                try (PreparedStatement ps = con.prepareStatement("SELECT g.NCPTO,g.TCPTO,g.DCPTO,g.IMPTE,g.PDSC,g.FVINI,g.FVFIN,"
                        + "c.DCPTO AS DESC_REAL,c.CUNI,c.TCONT FROM tesgpde g INNER JOIN tescpto c "
                        + "ON g.CIA=c.CIA AND g.CC=c.CC AND g.NCPTO=c.NCPTO "
                        + "WHERE g.CIA=? AND g.CC=? AND g.CESC=? AND g.TGPO='I' AND g.CGPO=? ORDER BY g.SEC")) {
                    ps.setString(1, cmbCia.getSelectedItem().toString());
                    ps.setString(2, cmbCC.getSelectedItem().toString());
                    ps.setString(3, txtCiclo.getText().trim());
                    ps.setString(4, plan.clave());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String real = rs.getString("DESC_REAL");
                            modAdeudos.addRow(filaNueva(PLAN, rs.getString("NCPTO"),
                                    real != null && !real.isBlank() ? real : rs.getString("DCPTO"), rs.getString("TCPTO"),
                                    "P".equalsIgnoreCase(rs.getString("TCONT")) ? "P" : "O",
                                    rs.getDouble("IMPTE") > 0 ? rs.getDouble("IMPTE") : rs.getDouble("CUNI"), 1,
                                    esColegiatura(rs.getString("TCPTO")) ? beca : 0, rs.getDouble("PDSC"), 0,
                                    rs.getString("FVINI"), rs.getString("FVFIN"), txtCiclo.getText().trim()));
                        }
                    }
                }
                subTabAdeudos.setSelectedIndex(0);
            } catch (Exception ex) {
                quitarPlan.run();
                avisar("Error al cargar el plan: " + ex.getMessage());
            }
            actualizarTotales.run();
        });

        JPanel pnlAdeudos = new JPanel(null);
        pnlAdeudos.setBackground(Color.WHITE);
        pnlAdeudos.setBorder(BorderFactory.createTitledBorder("Adeudos Pendientes (Doble clic para pagar)"));
        JScrollPane scrollAdeudos = new JScrollPane(tblAdeudos);
        scrollAdeudos.setBounds(15, 25, 825, 280);
        pnlAdeudos.add(scrollAdeudos);
        pnlAdeudos.add(new JLabel("Total Adeudo:")).setBounds(645, 315, 90, 25);
        pnlAdeudos.add(txtTotalAdeudo);

        JPanel pnlAPagar = new JPanel(null);
        pnlAPagar.setBackground(Color.WHITE);
        pnlAPagar.setBorder(BorderFactory.createTitledBorder("Conceptos a Liquidar en este Recibo"));
        JScrollPane scrollAPagar = new JScrollPane(tblAPagar);
        scrollAPagar.setBounds(15, 130, 825, 175);

        // Captura de un concepto que no está entre los adeudos del alumno.
        JTextField txtDescripcion = new JTextField();
        JTextField txtTotalConcepto = new JTextField("0.00");
        txtTotalConcepto.setEditable(false);
        txtTotalConcepto.setHorizontalAlignment(JTextField.RIGHT);
        com.toedter.calendar.JDateChooser txtFecInicio = new com.toedter.calendar.JDateChooser(new Date(), "dd/MM/yyyy");
        com.toedter.calendar.JDateChooser txtFecVence = new com.toedter.calendar.JDateChooser(new Date(), "dd/MM/yyyy");
        // Costo, cantidad, % beca, % descuento y % recargo.
        JTextField[] txtCaptura = new JTextField[5];
        for (int i = 0; i < txtCaptura.length; i++) {
            txtCaptura[i] = new JTextField("0.00");
            txtCaptura[i].setHorizontalAlignment(JTextField.RIGHT);
        }
        JButton btnAgregarConcepto = new JButton("OK");
        btnAgregarConcepto.setToolTipText("Agregar el concepto al recibo");
        String[] etiquetasCaptura = {"Concepto", "F. Inicio", "F. Venc.", "Costo Uni.", "Cantidad", "% Beca", "% Desc.", "% Rec."};
        java.awt.Component[] camposCaptura = {cmbConcepto, txtFecInicio, txtFecVence,
            txtCaptura[0], txtCaptura[1], txtCaptura[2], txtCaptura[3], txtCaptura[4]};
        int[] anchosCaptura = {235, 115, 115, 75, 60, 60, 60, 60};
        for (int i = 0, x = 15; i < camposCaptura.length; x += anchosCaptura[i++] + 6) {
            pnlAPagar.add(new JLabel(etiquetasCaptura[i])).setBounds(x, 20, anchosCaptura[i], 18);
            pnlAPagar.add(camposCaptura[i]).setBounds(x, 38, anchosCaptura[i], 25);
        }
        pnlAPagar.add(new JLabel("Descripción")).setBounds(15, 66, 235, 18);
        pnlAPagar.add(txtDescripcion).setBounds(15, 84, 477, 25);
        pnlAPagar.add(new JLabel("Total")).setBounds(499, 66, 75, 18);
        pnlAPagar.add(txtTotalConcepto).setBounds(499, 84, 141, 25);
        pnlAPagar.add(btnAgregarConcepto).setBounds(646, 84, 60, 25);
        pnlAPagar.add(chkAnualidad).setBounds(712, 84, 130, 25);
        chkAnualidad.addActionListener(e -> {
            if (!chkAnualidad.isSelected()) {
                desmarcarAnualidad.run();
                return;
            }
            chkAnualidad.setSelected(false);
            if (contextoCargado == null || !contextoCargado.equals(contextoActual.get())) {
                avisar("Primero selecciona al alumno.");
                return;
            }
            int colegiaturas = 0;
            int guardadas = 0;
            for (DefaultTableModel modelo : List.of(modAdeudos, modAPagar)) {
                for (int i = 0; i < modelo.getRowCount(); i++) {
                    if (!esColegiatura(modelo.getValueAt(i, 17)) || importe(modelo.getValueAt(i, 4)) <= 0) continue;
                    if (importe(modelo.getValueAt(i, 14)) > 0) {
                        avisar(modelo.getValueAt(i, 1) + " ya tiene otro descuento; no se puede aplicar la anualidad.");
                        return;
                    }
                    colegiaturas++;
                    if (!esCargoNuevo(modelo.getValueAt(i, 5))) guardadas++;
                }
            }
            try (Connection con = new ConDB().Conectar()) {
                if (con == null) return;
                int sinPagar = colegiaturasSinPagar(con, cmbCia.getSelectedItem().toString(),
                        txtCiclo.getText().trim(), txtMat.getText().trim());
                if (sinPagar == -1) {
                    avisar("El alumno ya pagó alguna colegiatura de este ciclo.\n"
                            + "La anualidad solo aplica al pagar todo el ciclo escolar.");
                    return;
                }
                if (colegiaturas == 0) {
                    avisar("El alumno no tiene colegiaturas por pagar en este ciclo.");
                    return;
                }
                if (sinPagar != guardadas) {
                    avisar("Los adeudos cambiaron. Vuelve a seleccionar al alumno.");
                    return;
                }
            } catch (SQLException ex) {
                avisar("Error al revisar las colegiaturas: " + ex.getMessage());
                return;
            }
            for (int i = 0; i < modAdeudos.getRowCount(); ) {
                if (esColegiatura(modAdeudos.getValueAt(i, 17)) && importe(modAdeudos.getValueAt(i, 4)) > 0) {
                    modAPagar.addRow(fila(modAdeudos, i));
                    modAdeudos.removeRow(i);
                } else i++;
            }
            descontarAnualidad(modAPagar);
            chkAnualidad.setSelected(true);
            actualizarTotales.run();
        });

        java.util.function.Supplier<Object[]> conceptoCapturado = () -> {
            ConceptoCatalogo cpt = (ConceptoCatalogo) cmbConcepto.getSelectedItem();
            SimpleDateFormat sql = new SimpleDateFormat("yyyy-MM-dd");
            return filaNueva(NUEVO, cpt.clave(), txtDescripcion.getText().trim(), cpt.tipo(), cpt.tcont(),
                    importe(txtCaptura[0].getText()), importe(txtCaptura[1].getText()), importe(txtCaptura[2].getText()),
                    importe(txtCaptura[3].getText()), importe(txtCaptura[4].getText()),
                    sql.format(txtFecInicio.getDate()), sql.format(txtFecVence.getDate()), txtCiclo.getText().trim());
        };
        Runnable calcularConcepto = () -> {
            String total = "0.00";
            try {
                if (cmbConcepto.getSelectedItem() != null && txtFecInicio.getDate() != null && txtFecVence.getDate() != null)
                    total = conceptoCapturado.get()[4].toString();
            } catch (IllegalArgumentException incompleto) {
                // Mientras se escribe, el importe puede estar incompleto; OK muestra el motivo.
            }
            txtTotalConcepto.setText(total);
        };
        for (JTextField campo : txtCaptura) campo.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { calcularConcepto.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { calcularConcepto.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { calcularConcepto.run(); }
        });
        cmbConcepto.addActionListener(e -> {
            ConceptoCatalogo cpt = (ConceptoCatalogo) cmbConcepto.getSelectedItem();
            double beca = 0;
            if (cpt != null && cpt.aplicaBeca() && !becaAlumno.isEmpty()) {
                try (Connection con = new ConDB().Conectar()) {
                    if (con != null) beca = Catalogo_Alumnos.porcentajeBeca(con, becaAlumno, cpt.tipo());
                } catch (SQLException ex) {
                    avisar("No se pudo consultar la beca: " + ex.getMessage());
                }
            }
            DecimalFormat df = new DecimalFormat("0.00");
            txtDescripcion.setText(cpt == null ? "" : cpt.descripcion());
            txtCaptura[0].setText(df.format(cpt == null ? 0 : cpt.costo()));
            txtCaptura[1].setText(cpt == null ? "0" : "1");
            txtCaptura[2].setText(df.format(beca));
            txtCaptura[3].setText("0.00");
            txtCaptura[4].setText("0.00");
            // La beca es la del alumno; solo se cambia en su catálogo.
            txtCaptura[2].setEditable(false);
            txtCaptura[3].setEditable(cpt != null && cpt.aplicaDescuento());
            txtCaptura[4].setEditable(cpt != null && cpt.aplicaRecargo());
        });
        btnAgregarConcepto.addActionListener(e -> {
            if (contextoCargado == null || !contextoCargado.equals(contextoActual.get())) {
                avisar("Primero selecciona al alumno.");
                return;
            }
            if (!(cmbConcepto.getSelectedItem() instanceof ConceptoCatalogo cpt)) {
                avisar("Selecciona el concepto.");
                return;
            }
            String descripcion = txtDescripcion.getText().trim();
            if (descripcion.isEmpty() || descripcion.length() > 50) {
                avisar("La descripción es obligatoria y admite hasta 50 caracteres.");
                return;
            }
            if (txtFecInicio.getDate() == null || txtFecVence.getDate() == null) {
                avisar("Indica las fechas de inicio y vencimiento.");
                return;
            }
            Object[] fila;
            try {
                fila = conceptoCapturado.get();
            } catch (NumberFormatException ex) {
                avisar("Revisa los importes y porcentajes.");
                return;
            } catch (IllegalArgumentException ex) {
                avisar(ex.getMessage());
                return;
            }
            if (importe(fila[4]) <= 0) {
                avisar("El total del concepto debe ser mayor que cero.");
                return;
            }
            if (esColegiatura(cpt.tipo()) || "I".equalsIgnoreCase(cpt.tipo())) {
                boolean repetido = false;
                for (DefaultTableModel modelo : List.of(modAdeudos, modAPagar))
                    for (int i = 0; i < modelo.getRowCount(); i++) repetido |= cpt.clave().equals(modelo.getValueAt(i, 0));
                try (Connection con = new ConDB().Conectar()) {
                    if (con == null) return;
                    repetido |= tieneCargoEscolar(con, cmbCia.getSelectedItem().toString(), txtCiclo.getText().trim(),
                            txtMat.getText().trim(), cpt.clave());
                } catch (SQLException ex) {
                    avisar("Error al revisar los cargos: " + ex.getMessage());
                    return;
                }
                if (repetido) {
                    avisar("El alumno ya tiene el cargo " + cpt + " en este ciclo.");
                    return;
                }
            }
            if (faltaColegiaturaAnterior(modAdeudos, fila)) return;
            if (chkAnualidad.isSelected() && esColegiatura(cpt.tipo())) {
                desmarcarAnualidad.run();
                avisar("Vuelve a marcar Anualidad para incluir la colegiatura agregada.");
            }
            modAPagar.addRow(fila);
            cmbConcepto.setSelectedIndex(-1);
            actualizarTotales.run();
        });
        pnlAPagar.add(scrollAPagar);
        pnlAPagar.add(new JLabel("Total a Pagar:")).setBounds(645, 315, 90, 25);
        String[] etiquetasSumas = {"Beca:", "Descuento:", "Recargo:"};
        for (int i = 0; i < txtSumas.length; i++) {
            pnlAPagar.add(new JLabel(etiquetasSumas[i])).setBounds(15 + i * 195, 315, 80, 25);
            pnlAPagar.add(txtSumas[i]).setBounds(95 + i * 195, 315, 90, 25);
        }
        pnlAPagar.add(txtTotalPagarTab1);

        subTabAdeudos.addTab("Adeudos", pnlAdeudos);
        subTabAdeudos.addTab("A Pagar", pnlAPagar);
        pnlConceptos.add(subTabAdeudos);

        // ------------------------------------------
        // TAB 2: REGISTRO DE PAGO
        // ------------------------------------------
        JPanel pnlPagos = new JPanel(null);
        pnlPagos.setBackground(Color.WHITE);

        JPanel pnlTotalPagar = new JPanel(null);
        pnlTotalPagar.setBackground(Color.WHITE);
        pnlTotalPagar.setBorder(BorderFactory.createTitledBorder("Conceptos a pagar en este recibo"));
        pnlTotalPagar.setBounds(10, 10, 860, 150);
        JTable tblResumenPago = new JTable(modAPagar);
        tblResumenPago.setName("resumenConceptosPago");
        // El resumen comparte importes; las claves internas siguen en el modelo del cobro.
        for (int i = COLUMNAS_CONCEPTO.length - 1; i >= 5; i--) tblResumenPago.removeColumn(tblResumenPago.getColumnModel().getColumn(i));
        tblResumenPago.getColumnModel().getColumn(1).setPreferredWidth(300);
        JScrollPane scrollResumenPago = new JScrollPane(tblResumenPago);
        scrollResumenPago.setColumnHeaderView(tblResumenPago.getTableHeader());
        scrollResumenPago.setBounds(15, 25, 825, 75);
        pnlTotalPagar.add(scrollResumenPago);
        pnlTotalPagar.add(new JLabel("Total a Pagar:")).setBounds(650, 110, 80, 25);
        txtTotalPagarTab2.setBounds(740, 110, 100, 25);
        pnlTotalPagar.add(txtTotalPagarTab2);
        pnlPagos.add(pnlTotalPagar);

        JPanel pnlRegPagos = new JPanel(null);
        pnlRegPagos.setBackground(Color.WHITE);
        pnlRegPagos.setBorder(BorderFactory.createTitledBorder("Instrumentos de Pago"));
        pnlRegPagos.setBounds(10, 170, 860, 290);

        pnlRegPagos.add(new JLabel("Forma Pago")).setBounds(15, 20, 90, 20);
        JTextField txtFpago = new JTextField("EF");
        txtFpago.setBounds(15, 40, 35, 25);
        JButton btnFpago = new JButton("▼");
        btnFpago.setFont(new Font("SansSerif", Font.PLAIN, 10));
        btnFpago.setMargin(new java.awt.Insets(0, 0, 0, 0));
        btnFpago.setBounds(50, 40, 20, 25);

        pnlRegPagos.add(new JLabel("Descripción")).setBounds(115, 20, 120, 20);
        JTextField txtFpagoDesc = new JTextField("01-EFECTIVO");
        txtFpagoDesc.setBounds(80, 40, 150, 25);
        txtFpagoDesc.setEditable(false);
        txtFpagoDesc.setBackground(new Color(240, 240, 240));
        buscador.configurar(txtFpago, txtFpagoDesc, btnFpago, dFormaPago, new String[]{"Clave", "Descripción"}, new int[]{60, 200}, null);

        pnlRegPagos.add(txtFpago); pnlRegPagos.add(btnFpago); pnlRegPagos.add(txtFpagoDesc);

        pnlRegPagos.add(new JLabel("Banco")).setBounds(240, 20, 60, 20);
        JTextField txtBanco = new JTextField();
        txtBanco.setBounds(240, 40, 35, 25);
        JButton btnBanco = new JButton("▼");
        btnBanco.setFont(new Font("SansSerif", Font.PLAIN, 10));
        btnBanco.setMargin(new java.awt.Insets(0, 0, 0, 0));
        btnBanco.setBounds(275, 40, 20, 25);
        buscador.configurar(txtBanco, null, btnBanco, dBanco, new String[]{"Clave", "Descripción"}, new int[]{60, 200}, null);
        pnlRegPagos.add(txtBanco); pnlRegPagos.add(btnBanco);

        pnlRegPagos.add(new JLabel("Cta Pago")).setBounds(305, 20, 70, 20);
        JTextField txtCtaPago = new JTextField();
        txtCtaPago.setBounds(305, 40, 80, 25);
        pnlRegPagos.add(txtCtaPago);

        pnlRegPagos.add(new JLabel("Referencia")).setBounds(395, 20, 80, 20);
        JTextField txtReferencia = new JTextField();
        txtReferencia.setBounds(395, 40, 100, 25);
        pnlRegPagos.add(txtReferencia);

        pnlRegPagos.add(new JLabel("Fecha")).setBounds(505, 20, 80, 20);
        com.toedter.calendar.JDateChooser txtFecPago = new com.toedter.calendar.JDateChooser();
        txtFecPago.setDateFormatString("dd/MM/yyyy");
        txtFecPago.setDate(new Date());
        txtFecPago.setBounds(505, 40, 110, 25);
        pnlRegPagos.add(txtFecPago);

        pnlRegPagos.add(new JLabel("Importe")).setBounds(625, 20, 60, 20);
        JTextField txtImportePago = new JTextField("0.00");
        txtImportePago.setBounds(625, 40, 80, 25);
        txtImportePago.setHorizontalAlignment(JTextField.RIGHT);
        pnlRegPagos.add(txtImportePago);

        JButton btnOkPago = new JButton("OK");
        btnOkPago.setBounds(715, 40, 55, 25);
        pnlRegPagos.add(btnOkPago);

        JScrollPane scrollInstr = new JScrollPane(tblInstr);
        scrollInstr.setBounds(15, 80, 825, 120);
        pnlRegPagos.add(scrollInstr);

        pnlRegPagos.add(new JLabel("Total Cubierto:")).setBounds(460, 210, 90, 25);
        txtTotalInstr.setBounds(550, 210, 100, 25);
        pnlRegPagos.add(txtTotalInstr);
        pnlRegPagos.add(new JLabel("Saldo Pendiente:")).setBounds(430, 240, 120, 25);
        txtSaldoInstr.setBounds(550, 240, 100, 25);
        pnlRegPagos.add(txtSaldoInstr);

        JButton btnAceptarCobro = new JButton("Aceptar y Cobrar");
        btnAceptarCobro.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnAceptarCobro.setBounds(680, 210, 150, 55);
        pnlRegPagos.add(btnAceptarCobro);

        pestanas.addChangeListener(e -> {
            if (pestanas.getSelectedIndex() == 1) {
                double totalAPagarVal = 0.0;
                try {
                    totalAPagarVal = Double.parseDouble(txtTotalPagarTab2.getText().replace(",", ""));
                } catch (Exception ignored) {}

                double totalReg = sumarImportes(modInstr, 7);
                double saldoVal = totalAPagarVal - totalReg;
                DecimalFormat df = new DecimalFormat("#,##0.00");

                txtTotalInstr.setText(df.format(totalReg));
                txtSaldoInstr.setText(df.format(saldoVal));
                txtImportePago.setText(df.format(Math.max(0, saldoVal)));
            }
        });

        btnOkPago.addActionListener(e -> {
            try {
                double imp = Double.parseDouble(txtImportePago.getText().trim().replace(",", ""));
                if (imp <= 0) {
                    JOptionPane.showMessageDialog(this, "Ingrese un importe válido.");
                    return;
                }
                double totalAPagarActual = Double.parseDouble(txtTotalPagarTab2.getText().trim().replace(",", ""));
                double restante = totalAPagarActual - sumarImportes(modInstr, 7);
                if (imp - restante > 0.005) {
                    DecimalFormat dfAviso = new DecimalFormat("#,##0.00");
                    JOptionPane.showMessageDialog(this,
                            "El importe (" + dfAviso.format(imp) + ") es mayor que el saldo por cubrir ("
                            + dfAviso.format(Math.max(0, restante)) + ").\n"
                            + "Si el cargo no es correcto (por ejemplo, la beca cambió), corrígelo en el "
                            + "Catálogo de Alumnos y vuelve a consultar al alumno.",
                            "Importe excedido", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                String formaPago = txtFpago.getText().trim();
                if (formaPago.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Selecciona una forma de pago.");
                    return;
                }
                SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy");
                String fechaStr = txtFecPago.getDate() != null ? sdf.format(txtFecPago.getDate()) : "";
                if (fechaStr.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Selecciona la fecha del pago.");
                    return;
                }

                String bancoClave = txtBanco.getText().trim();
                String bancoDescripcion = "";
                for (Object[] banco : dBanco) {
                    if (banco[0] != null && bancoClave.equals(banco[0].toString())) {
                        bancoDescripcion = banco[1] != null ? banco[1].toString() : "";
                        break;
                    }
                }

                modInstr.addRow(new Object[]{
                    formaPago,
                    txtFpagoDesc.getText().trim(),
                    bancoClave,
                    bancoDescripcion,
                    txtCtaPago.getText().trim(),
                    txtReferencia.getText().trim(),
                    fechaStr,
                    imp
                });

                double totalReg = sumarImportes(modInstr, 7);
                DecimalFormat df = new DecimalFormat("#,##0.00");
                txtTotalInstr.setText(df.format(totalReg));

                double totalAPagarVal = Double.parseDouble(txtTotalPagarTab2.getText().trim().replace(",", ""));
                double saldoVal = totalAPagarVal - totalReg;
                txtSaldoInstr.setText(df.format(saldoVal));
                txtImportePago.setText(df.format(Math.max(0, saldoVal)));

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Error en el formato del importe.");
            }
        });

        tblInstr.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                if (evt.getClickCount() == 2 && tblInstr.getSelectedRow() != -1) {
                    modInstr.removeRow(tblInstr.getSelectedRow());
                    DecimalFormat df = new DecimalFormat("#,##0.00");
                    double totalReg = sumarImportes(modInstr, 7);
                    double totalAPagar = sumarImportes(modAPagar, 4);
                    txtTotalInstr.setText(df.format(totalReg));
                    txtSaldoInstr.setText(df.format(totalAPagar - totalReg));
                    txtImportePago.setText(df.format(Math.max(0, totalAPagar - totalReg)));
                }
            }
        });

        pnlPagos.add(pnlRegPagos);

        // ------------------------------------------
        // TAB 3: IMPRESIÓN DE COMPROBANTE (RO / RP)
        // ------------------------------------------
        JPanel pnlImpresion = new JPanel(null);
        pnlImpresion.setBackground(Color.WHITE);

        JPanel pnlRecibo = new JPanel(null);
        pnlRecibo.setBackground(Color.WHITE);
        pnlRecibo.setBorder(BorderFactory.createTitledBorder("Emisión y Reimpresión de Recibo"));
        pnlRecibo.setBounds(10, 20, 860, 80);

        JTextField txtNumReciboGen = new JTextField();
        txtNumReciboGen.setEditable(false);
        txtNumReciboGen.setFont(new Font("Segoe UI", Font.BOLD, 13));

        pnlRecibo.add(new JLabel("Número de Recibo:")).setBounds(30, 30, 120, 25);
        txtNumReciboGen.setBounds(150, 30, 100, 25);
        pnlRecibo.add(txtNumReciboGen);

        JButton btnImpRecibo = new JButton("Imprimir Recibo (Físico / PDF)");
        btnImpRecibo.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnImpRecibo.setBounds(270, 27, 240, 32);
        pnlRecibo.add(btnImpRecibo);

        JButton btnLimpiarCobranza = new JButton("Nuevo Cobro");
        btnLimpiarCobranza.setBounds(530, 27, 130, 32);
        pnlRecibo.add(btnLimpiarCobranza);

        pnlImpresion.add(pnlRecibo);

        btnLimpiarCobranza.addActionListener(e -> {
            txtMat.setText("");
            txtNombreAlum.setText("");
            txtGrado.setText("");
            txtGrupo.setText("");
            txtCodBeca.setText("");
            rbBecaNo.setSelected(true);
            limpiarAlumno.run();
            listaConceptosCobrados.clear();
            listaPagosCobrados.clear();
            totalCobrado = 0.0;
            txtTotalInstr.setText("0.00");
            txtSaldoInstr.setText("0.00");
            txtImportePago.setText("0.00");
            pestanas.setSelectedIndex(0);
        });

        // =========================================================================
        // MOTOR DE IMPRESIÓN CON FORMATOS EXACTOS RO Y RP (SEGÚN LOS PDFS)
        // =========================================================================
        btnImpRecibo.addActionListener(e -> {
            String numRecibo = txtNumReciboGen.getText().trim();
            if (numRecibo.isEmpty() || totalCobrado <= 0) {
                JOptionPane.showMessageDialog(this, "No hay cobros aplicados para imprimir.", "Atención", JOptionPane.WARNING_MESSAGE);
                return;
            }

            SimpleDateFormat sdfFecha = new SimpleDateFormat("dd/MM/yyyy");
            SimpleDateFormat sdfHora = new SimpleDateFormat("HH:mm:ss");
            String fechaHoy = sdfFecha.format(new Date());
            String horaHoy = sdfHora.format(new Date());

            String matricula = txtMat.getText().trim();
            String alumno = txtNombreAlum.getText().trim();
            String cia = cmbCia.getSelectedItem().toString();
            String cc = cmbCC.getSelectedItem().toString();
            String ciclo = txtCiclo.getText().trim();
            String grado = txtGrado.getText().trim();
            String grupo = txtGrupo.getText().trim();

            java.awt.print.Printable documento = (g, pf, pageIndex) -> {
                if (pageIndex > 0) return Printable.NO_SUCH_PAGE;

                Graphics2D g2d = (Graphics2D) g;
                g2d.translate(pf.getImageableX(), pf.getImageableY());
                DecimalFormat df = new DecimalFormat("#,##0.00");

                int y = 35;

                // -------------------------------------------------------------
                // ENCABEZADO: DIFERENCIACIÓN SEGÚN TIPO DE RECIBO (RO vs RP)
                // -------------------------------------------------------------
                if ("RO".equalsIgnoreCase(tipoReciboGenerado)) {
                    // FORMATO OFICIAL PREIMPRESO (Colegiaturas e Inscripciones)
                    g2d.setFont(new Font("SansSerif", Font.BOLD, 12));
                    g2d.drawString("UNIDAD ESCOLAR BENAVENTE, A.C.", 35, y);
                    g2d.setFont(new Font("SansSerif", Font.BOLD, 9));
                    g2d.drawString("RECIBO " + numRecibo + " RO", 430, y);
                    y += 12;

                    g2d.setFont(new Font("SansSerif", Font.PLAIN, 7));
                    g2d.drawString("JARDIN DE NIÑOS  -  PRIMARIA  -  SECUNDARIA  -  BACHILLERATO", 35, y);
                    g2d.drawString("Fecha Recibo: " + fechaHoy, 430, y);
                    y += 10;

                    g2d.drawString("R.F.C. UEB-820625-896 | Prolongación Av. Lerdo de Tejada #3613", 35, y);
                    g2d.drawString("TEHUACAN, PUEBLA A " + fechaHoy + " " + horaHoy, 330, y);
                    y += 10;
                    g2d.drawString("C.P. 75760, Tehuacán, Puebla  Tel: (238) 382-1630", 35, y);
                } else {
                    // FORMATO PARTICULAR (Constancias, Entrenamientos, Cuotas)
                    g2d.setFont(new Font("SansSerif", Font.BOLD, 11));
                    g2d.drawString("UNIDAD ESCOLAR BENAVENTE (" + descripcionSeccion.toUpperCase() + ")", 35, y);
                    g2d.setFont(new Font("SansSerif", Font.PLAIN, 8));
                    g2d.drawString("Fecha: " + fechaHoy, 450, y);
                    y += 12;

                    g2d.drawString("PROLONGACION AV. LERDO DE TEJADA #3613 Col. FRACC. REFORMA Pob: TEHUACAN Edo: PUE", 35, y);
                    g2d.drawString("Hora: " + horaHoy, 450, y);
                    y += 10;

                    g2d.drawString("C.P. 75760  R.F.C. UEB-820625-899", 35, y);
                    g2d.setFont(new Font("SansSerif", Font.BOLD, 8));
                    g2d.drawString("Num. Recibo " + numRecibo + " RP", 430, y);
                }

                y += 14;
                g2d.drawLine(35, y, 540, y);
                y += 12;

                // DATOS DEL ALUMNO
                g2d.setFont(new Font("SansSerif", Font.PLAIN, 8));
                g2d.drawString("Matrícula: " + matricula, 35, y);
                g2d.drawString("Nombre: " + alumno, 180, y);
                y += 11;
                g2d.drawString("Cia: " + cia + "   C. Costo: " + cc + "   Sección: " + formatoSeccion(cc) + "   Ciclo: " + ciclo + "   Grado: " + grado + "   Grupo: " + grupo, 35, y);
                y += 8;
                g2d.drawLine(35, y, 540, y);
                y += 12;

                // TABLA DE CONCEPTOS
                g2d.setFont(new Font("SansSerif", Font.BOLD, 7));
                g2d.drawString("Concepto / Descripción", 35, y);
                g2d.drawString("Importe", 230, y);
                g2d.drawString("Pagado", 275, y);
                g2d.drawString("FVenc", 315, y);
                g2d.drawString("Desc", 360, y);
                g2d.drawString("% Beca", 395, y);
                g2d.drawString("% Rec", 435, y);
                g2d.drawString("Pago", 475, y);
                g2d.drawString("Saldo", 515, y);
                y += 4;
                g2d.drawLine(35, y, 540, y);
                y += 11;

                g2d.setFont(new Font("SansSerif", Font.PLAIN, 7));
                for (ConceptoImpresion ci : listaConceptosCobrados) {
                    String cptoTxt = ci.ncpto + " " + ci.dcpto;
                    if (cptoTxt.length() > 38) cptoTxt = cptoTxt.substring(0, 36) + "..";

                    g2d.drawString(cptoTxt, 35, y);
                    g2d.drawString(df.format(ci.importe), 230, y);
                    g2d.drawString(df.format(ci.pagadoPrev), 275, y);
                    g2d.drawString(ci.fven, 315, y);
                    g2d.drawString(df.format(ci.desc), 360, y);
                    g2d.drawString(df.format(ci.pBeca), 395, y);
                    g2d.drawString(df.format(ci.pRec), 435, y);
                    g2d.drawString(df.format(ci.pago), 475, y);
                    g2d.drawString(df.format(ci.saldo), 515, y);
                    y += 11;
                }

                y += 5;
                g2d.drawLine(35, y, 540, y);
                y += 12;

                // IMPORTE CON LETRA Y TOTAL
                g2d.setFont(new Font("SansSerif", Font.BOLD, 8));
                g2d.drawString("***** " + convertirNumeroALetras(totalCobrado) + " *****", 35, y);
                g2d.drawString("Total: $" + df.format(totalCobrado), 460, y);
                y += 14;
                g2d.drawLine(35, y, 540, y);
                y += 12;

                // FORMAS DE PAGO DESGLOSADAS
                g2d.setFont(new Font("SansSerif", Font.BOLD, 7));
                g2d.drawString("FORMAS DE PAGO:", 35, y);
                g2d.drawString("BANCO", 180, y);
                g2d.drawString("REFERENCIA", 270, y);
                g2d.drawString("FECHA", 380, y);
                g2d.drawString("IMPORTE", 475, y);
                y += 10;

                g2d.setFont(new Font("SansSerif", Font.PLAIN, 7));
                for (PagoImpresion pi : listaPagosCobrados) {
                    g2d.drawString(pi.formaPago, 35, y);
                    g2d.drawString(pi.banco, 180, y);
                    g2d.drawString(pi.referencia, 270, y);
                    g2d.drawString(pi.fecha, 380, y);
                    g2d.drawString("$" + df.format(pi.importe), 475, y);
                    y += 10;
                }

                return Printable.PAGE_EXISTS;
            };

            javax.swing.table.DefaultTableModel datos = new javax.swing.table.DefaultTableModel(new String[]{
                "Recibo", "Tipo", "Fecha", "Matrícula", "Alumno", "Concepto", "Descripción", "Vencimiento",
                "Importe", "Pagado", "Descuento", "% Beca", "% Recargo", "Pago", "Saldo"}, 0);
            for (ConceptoImpresion ci : listaConceptosCobrados) {
                datos.addRow(new Object[]{numRecibo, tipoReciboGenerado, fechaHoy, matricula, alumno, ci.ncpto, ci.dcpto, ci.fven,
                    ci.importe, ci.pagadoPrev, ci.desc, ci.pBeca, ci.pRec, ci.pago, ci.saldo});
            }
            datos.addRow(new Object[0]);
            datos.addRow(new Object[]{"Forma de pago", "Banco", "Referencia", "Fecha", "Importe"});
            for (PagoImpresion pi : listaPagosCobrados) {
                datos.addRow(new Object[]{pi.formaPago, pi.banco, pi.referencia, pi.fecha, pi.importe});
            }
            VentanaImpresion.mostrar(this, "Recibo " + numRecibo + " " + tipoReciboGenerado, documento, datos);
        });

        // ==========================================
        // EVENTO ACEPTAR COBRO (TRANSACCIONAL)
        // ==========================================
        btnAceptarCobro.addActionListener(e -> {
            Connection con = null;
            String bloqueoFolio = null;
            record CargoInsertado(DefaultTableModel modelo, int fila, Object marca, int id) { }
            List<CargoInsertado> insertados = new ArrayList<>();
            List<Integer> conAnualidad = new ArrayList<>();
            try {
                double totalSeleccionado = sumarImportes(modAPagar, 4);
                double totalInstrumentos = sumarImportes(modInstr, 7);
                if (totalInstrumentos - totalSeleccionado > 0.01) {
                    JOptionPane.showMessageDialog(this,
                            "Las formas de pago suman más que el total a pagar. Quita el excedente "
                            + "(doble clic sobre la forma de pago) antes de cobrar.",
                            "Atención", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                if (totalSeleccionado - totalInstrumentos > 0.01) {
                    JOptionPane.showMessageDialog(this, "El importe registrado no cubre el saldo total a pagar.", "Atención", JOptionPane.WARNING_MESSAGE);
                    return;
                }

                if (modAPagar.getRowCount() == 0) {
                    JOptionPane.showMessageDialog(this, "No hay conceptos seleccionados para pagar.", "Atención", JOptionPane.WARNING_MESSAGE);
                    return;
                }

                if (modInstr.getRowCount() == 0) {
                    JOptionPane.showMessageDialog(this, "Debe registrar al menos un método de pago.", "Atención", JOptionPane.WARNING_MESSAGE);
                    return;
                }

                // Se revisa otra vez: pudo retirarse un mes anterior después de elegir los siguientes.
                for (int i = 0; i < modAPagar.getRowCount(); i++) {
                    if (faltaColegiaturaAnterior(modAdeudos, fila(modAPagar, i))) return;
                }
                if (contextoCargado == null || !contextoCargado.equals(contextoActual.get())) {
                    avisar("Los datos del alumno cambiaron. Vuelve a seleccionarlo antes de cobrar.");
                    return;
                }

                String matricula = txtMat.getText().trim();
                String cia = cmbCia.getSelectedItem().toString();
                String cc = cmbCC.getSelectedItem().toString();
                String ciclo = txtCiclo.getText().trim();
                String grado = txtGrado.getText().trim();
                String grupo = txtGrupo.getText().trim();
                String usuarioSesionActiva = com.mycompany.benaedu.SesionUsuario.usuario();

                boolean contieneOficial = false;
                boolean contieneParticular = false;
                for (int i = 0; i < modAPagar.getRowCount(); i++) {
                    String tipoCuenta = modAPagar.getValueAt(i, 8) != null
                            ? modAPagar.getValueAt(i, 8).toString().trim() : "O";
                    if ("P".equalsIgnoreCase(tipoCuenta)) {
                        contieneParticular = true;
                    } else {
                        contieneOficial = true;
                    }
                }
                if (contieneOficial && contieneParticular) {
                    JOptionPane.showMessageDialog(this,
                            "Los conceptos oficiales y particulares deben cobrarse en recibos separados.",
                            "Atención", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                tipoReciboGenerado = contieneParticular ? "RP" : "RO";

                SimpleDateFormat sdfSql = new SimpleDateFormat("yyyy-MM-dd");
                String fecReciboStr = txtFecRecibo.getDate() != null ? sdfSql.format(txtFecRecibo.getDate()) : sdfSql.format(new Date());

                con = new ConDB().Conectar();
                if (con == null) return;
                con.setAutoCommit(false);

                // 1. Obtener Cajero (NCAJ)
                int ncajVal = com.mycompany.benaedu.services.UsuariosCajeros.exigirParaCobrar(con, cia, "Cobranza Escolar");

                // 2. Serializar la asignación del folio sin modificar el esquema de la base.
                bloqueoFolio = "benaedu_recibo_" + cia;
                try (PreparedStatement psLock = con.prepareStatement("SELECT GET_LOCK(?,10)")) {
                    psLock.setString(1, bloqueoFolio);
                    try (ResultSet rsLock = psLock.executeQuery()) {
                        if (!rsLock.next() || rsLock.getInt(1) != 1) {
                            throw new SQLException("No fue posible reservar un número de recibo. Intenta nuevamente.");
                        }
                    }
                }

                // 3. Generar Folio NREC
                int numReciboVal;
                PreparedStatement psNrec = con.prepareStatement("SELECT COALESCE(MAX(CAST(NREC AS UNSIGNED)), 0) + 1 AS SIG_REC FROM tesralu WHERE CIA = ?");
                psNrec.setString(1, cia);
                ResultSet rsNrec = psNrec.executeQuery();
                if (!rsNrec.next()) {
                    throw new SQLException("No fue posible generar el número de recibo.");
                }
                numReciboVal = rsNrec.getInt("SIG_REC");
                rsNrec.close(); psNrec.close();

                String nrecStr = String.valueOf(numReciboVal);

                // Los conceptos capturados y todo el plan se guardan como adeudos antes de cobrarlos.
                boolean conPlan = false;
                for (DefaultTableModel modelo : List.of(modAPagar, modAdeudos))
                    for (int i = 0; i < modelo.getRowCount(); i++) conPlan |= PLAN.equals(modelo.getValueAt(i, 5));
                if (conPlan && tieneCargoEscolar(con, cia, ciclo, matricula, ""))
                    throw new SQLException("El alumno ya tiene inscripción o colegiaturas. Vuelve a seleccionarlo.");
                for (DefaultTableModel modelo : List.of(modAPagar, modAdeudos)) {
                    for (int i = 0; i < modelo.getRowCount(); i++) {
                        Object marca = modelo.getValueAt(i, 5);
                        if (!esCargoNuevo(marca)) continue;
                        int id = insertarCargo(con, sinAnualidad(fila(modelo, i)), cia, cc, seccionAlumno, matricula, grado, grupo,
                                becaAlumno, tipoBecaAlumno, ncajVal, usuarioSesionActiva);
                        insertados.add(new CargoInsertado(modelo, i, marca, id));
                        modelo.setValueAt(id, i, 5);
                    }
                }

                if (chkAnualidad.isSelected()) {
                    List<Integer> filas = new ArrayList<>();
                    for (int i = 0; i < modAPagar.getRowCount(); i++)
                        if (importe(modAPagar.getValueAt(i, 19)) > 0) filas.add(i);
                    if (colegiaturasSinPagar(con, cia, ciclo, matricula) != filas.size())
                        throw new SQLException("La anualidad requiere pagar todas las colegiaturas del ciclo. "
                                + "Vuelve a seleccionar al alumno.");
                    for (int i : filas) {
                        int id = Integer.parseInt(modAPagar.getValueAt(i, 5).toString());
                        aplicarAnualidad(con, cia, cc, ciclo, matricula, id, importe(modAPagar.getValueAt(i, 19)), usuarioSesionActiva);
                        conAnualidad.add(id);
                    }
                }

                // 4. Inserción de conceptos en tesralu y actualización en tescalu
                String sqlInsRalu = "INSERT INTO tesralu (CIA, CC, SECC, PESC, TALU, CESC, GRADO, GRUPO, MAT, NOMALU, NREC, TREC, FREC, " +
                                    "NFAC, TFAC, FFAC, IDCPT, NCPTO, TCPTO, DCPTO, TCONT, CMON, TCAMB, CUNIMN, CANT, IMPMN, " +
                                    "TDSC, PDSC, IDSCMN, PREC, IRECMN, TBECA, CBECA, PBEC, IBECMN, IMPTMN, IPENMN, FVEN, FCON, " +
                                    "IPAGMN, FPAG, CUNIME, IMPME, IPAGME, NCAJ, RELPOL, RELPOC, MCAN, USER, FEAC, HOAC) " +
                                    "VALUES (?, ?, ?, 'P', ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, '', NULL, ?, ?, ?, ?, ?, 'MXP', 1, ?, ?, ?, " +
                                    "?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, 0, 0, 0, ?, 0, 0, '', ?, CURDATE(), DATE_FORMAT(NOW(), '%r'))";

                PreparedStatement psRalu = con.prepareStatement(sqlInsRalu);
                PreparedStatement psCalu = con.prepareStatement(
                        "UPDATE tescalu SET IPAGMN=IMPTMN,IPENMN=0 " +
                        "WHERE CIA=? AND CC=? AND CESC=? AND MAT=? AND IDCPT=? " +
                        "AND IPENMN>0 AND COALESCE(MCAN,'')=''");

                listaConceptosCobrados.clear();
                double totalConfirmado = 0.0;

                for (int i = 0; i < modAPagar.getRowCount(); i++) {
                    String idCpt = modAPagar.getValueAt(i, 5).toString();
                    String cicloFila = modAPagar.getValueAt(i, 7) != null ? modAPagar.getValueAt(i, 7).toString() : ciclo;

                    PreparedStatement psReadCpt = con.prepareStatement(
                        "SELECT SECC,TALU,NCPTO,TCPTO,DCPTO,TCONT,CUNIMN,CANT,IMPMN," +
                        "TDSC,PDSC,IDSCMN,PREC,IRECMN,TBECA,CBECA,PBEC,IBECMN,IMPTMN," +
                        "IPAGMN,IPENMN,FVEN,FCON FROM tescalu " +
                        "WHERE CIA=? AND CC=? AND CESC=? AND MAT=? AND IDCPT=? " +
                        "AND IPENMN>0 AND COALESCE(MCAN,'')='' FOR UPDATE"
                    );
                    psReadCpt.setString(1, cia);
                    psReadCpt.setString(2, cc);
                    psReadCpt.setString(3, cicloFila);
                    psReadCpt.setString(4, matricula);
                    psReadCpt.setString(5, idCpt);
                    ResultSet rsCpt = psReadCpt.executeQuery();

                    if (!rsCpt.next()) {
                        throw new SQLException("El concepto " + idCpt
                                + " ya no tiene saldo pendiente. Actualiza la consulta.");
                    } else {
                        double impBruto = rsCpt.getDouble("IMPMN");
                        double impNeto = rsCpt.getDouble("IMPTMN");
                        double pagadoPrevio = rsCpt.getDouble("IPAGMN");
                        double saldoPendiente = rsCpt.getDouble("IPENMN");
                        double cantVal = rsCpt.getDouble("CANT") > 0 ? rsCpt.getDouble("CANT") : 1.0;
                        totalConfirmado += saldoPendiente;

                        psRalu.setString(1, cia);
                        psRalu.setString(2, cc);
                        psRalu.setString(3, rsCpt.getString("SECC") != null ? rsCpt.getString("SECC") : seccionAlumno);
                        psRalu.setString(4, rsCpt.getString("TALU") != null ? rsCpt.getString("TALU") : "O");
                        psRalu.setString(5, cicloFila);
                        psRalu.setString(6, grado);
                        psRalu.setString(7, grupo);
                        psRalu.setString(8, matricula);
                        psRalu.setString(9, txtNombreAlum.getText().trim());
                        psRalu.setString(10, nrecStr);
                        psRalu.setString(11, tipoReciboGenerado);
                        psRalu.setString(12, fecReciboStr);
                        psRalu.setString(13, idCpt);
                        psRalu.setString(14, rsCpt.getString("NCPTO"));
                        psRalu.setString(15, rsCpt.getString("TCPTO"));
                        psRalu.setString(16, rsCpt.getString("DCPTO"));
                        psRalu.setString(17, rsCpt.getString("TCONT") != null ? rsCpt.getString("TCONT") : "O");
                        psRalu.setDouble(18, rsCpt.getDouble("CUNIMN"));
                        psRalu.setDouble(19, cantVal);
                        psRalu.setDouble(20, impBruto);
                        psRalu.setString(21, rsCpt.getString("TDSC") != null ? rsCpt.getString("TDSC") : "");
                        psRalu.setDouble(22, rsCpt.getDouble("PDSC"));
                        psRalu.setDouble(23, rsCpt.getDouble("IDSCMN"));
                        psRalu.setDouble(24, rsCpt.getDouble("PREC"));
                        psRalu.setDouble(25, rsCpt.getDouble("IRECMN"));
                        psRalu.setString(26, rsCpt.getString("TBECA") != null ? rsCpt.getString("TBECA") : "");
                        psRalu.setString(27, rsCpt.getString("CBECA") != null ? rsCpt.getString("CBECA") : "");
                        psRalu.setDouble(28, rsCpt.getDouble("PBEC"));
                        psRalu.setDouble(29, rsCpt.getDouble("IBECMN"));
                        psRalu.setDouble(30, impNeto);
                        psRalu.setString(31, rsCpt.getString("FVEN"));

                        String fcon = rsCpt.getString("FCON");
                        if (fcon == null || fcon.trim().isEmpty() || fcon.equals("0000-00-00")) {
                            psRalu.setNull(32, java.sql.Types.DATE);
                        } else {
                            psRalu.setDate(32, java.sql.Date.valueOf(fcon));
                        }

                        psRalu.setDouble(33, saldoPendiente);
                        psRalu.setString(34, fecReciboStr);
                        psRalu.setInt(35, ncajVal);
                        psRalu.setString(36, usuarioSesionActiva);
                        psRalu.executeUpdate();

                        // Guardar para el generador de impresión
                        ConceptoImpresion ci = new ConceptoImpresion();
                        ci.ncpto = rsCpt.getString("NCPTO");
                        ci.dcpto = rsCpt.getString("DCPTO");
                        ci.importe = impBruto;
                        ci.pagadoPrev = pagadoPrevio;
                        ci.fven = rsCpt.getDate("FVEN") != null ? new SimpleDateFormat("dd/MM/yyyy").format(rsCpt.getDate("FVEN")) : "";
                        ci.desc = rsCpt.getDouble("IDSCMN");
                        ci.pBeca = rsCpt.getDouble("PBEC");
                        ci.pRec = rsCpt.getDouble("PREC");
                        ci.pago = saldoPendiente;
                        ci.saldo = 0.0;
                        listaConceptosCobrados.add(ci);
                    }
                    rsCpt.close(); psReadCpt.close();

                    psCalu.setString(1, cia);
                    psCalu.setString(2, cc);
                    psCalu.setString(3, cicloFila);
                    psCalu.setString(4, matricula);
                    psCalu.setString(5, idCpt);
                    psCalu.addBatch();
                }

                if (Math.abs(totalConfirmado - totalInstrumentos) > 0.01) {
                    throw new SQLException(
                            "Los saldos cambiaron mientras se preparaba el cobro. Vuelve a seleccionar los conceptos.");
                }

                int[] conceptosActualizados = psCalu.executeBatch();
                for (int actualizados : conceptosActualizados) {
                    if (actualizados == 0) {
                        throw new SQLException(
                                "No se pudo actualizar uno de los conceptos. El cobro fue cancelado.");
                    }
                }
                psCalu.close();
                psRalu.close();

                // 5. Inserción de formas de pago en tespalu
                String sqlInsPalu = "INSERT INTO tespalu (CIA, CC, SECC, CESC, PESC, MAT, TALU, GRADO, NREC, TREC, FREC, " +
                                    "IDPAG, FDEP, FCON, CMON, TCAMB, IMPMN, IMPME, CCTA, FMAPAG, BCOPAG, CTAPAG, REFPAG, " +
                                    "FPAG, SPAG, RELPOL, RELPOC, MCAN, RELFMA, NCAJ, USER, FEAC, HOAC) " +
                                    "VALUES (?, ?, ?, ?, 'P', ?, 'O', ?, ?, ?, ?, 0, NULL, NULL, 'MXP', 1, ?, 0, '', ?, ?, ?, ?, ?, '', 0, 0, '', '', ?, ?, CURDATE(), DATE_FORMAT(NOW(), '%r'))";

                PreparedStatement psPalu = con.prepareStatement(sqlInsPalu);
                listaPagosCobrados.clear();

                for (int j = 0; j < modInstr.getRowCount(); j++) {
                    String fmaPag = modInstr.getValueAt(j, 0).toString();
                    String descFma = modInstr.getValueAt(j, 1).toString();
                    String bcoPag = modInstr.getValueAt(j, 2).toString();
                    String descBanco = modInstr.getValueAt(j, 3) != null
                            ? modInstr.getValueAt(j, 3).toString() : "";
                    String ctaPag = modInstr.getValueAt(j, 4).toString();
                    String refPag = modInstr.getValueAt(j, 5).toString();
                    String fPagStr = modInstr.getValueAt(j, 6).toString();
                    double impInst = Double.parseDouble(modInstr.getValueAt(j, 7).toString().replace(",", ""));

                    Date dFp = new SimpleDateFormat("dd/MM/yyyy").parse(fPagStr);
                    String fPagSql = sdfSql.format(dFp);

                    psPalu.setString(1, cia);
                    psPalu.setString(2, cc);
                    psPalu.setString(3, seccionAlumno);
                    psPalu.setString(4, ciclo);
                    psPalu.setString(5, matricula);
                    psPalu.setString(6, grado);
                    psPalu.setString(7, nrecStr);
                    psPalu.setString(8, tipoReciboGenerado);
                    psPalu.setString(9, fecReciboStr);
                    psPalu.setDouble(10, impInst);
                    psPalu.setString(11, fmaPag);
                    psPalu.setString(12, bcoPag);
                    psPalu.setString(13, ctaPag);
                    psPalu.setString(14, refPag);
                    psPalu.setString(15, fPagSql);
                    psPalu.setInt(16, ncajVal);
                    psPalu.setString(17, usuarioSesionActiva);
                    psPalu.addBatch();

                    PagoImpresion pi = new PagoImpresion();
                    pi.formaPago = descFma;
                    pi.banco = descBanco;
                    pi.referencia = refPag;
                    pi.fecha = fPagStr;
                    pi.importe = impInst;
                    listaPagosCobrados.add(pi);
                }

                psPalu.executeBatch();
                psPalu.close();

                con.commit();
                try (PreparedStatement psUnlock = con.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                    psUnlock.setString(1, bloqueoFolio);
                    psUnlock.executeQuery();
                } catch (Exception ignored) {}
                bloqueoFolio = null;
                con.setAutoCommit(true);
                con.close();
                con = null;

                totalCobrado = totalConfirmado;
                txtNumReciboGen.setText(nrecStr);

                JOptionPane.showMessageDialog(this, "¡Cobro registrado con éxito!\nRecibo generado: " + nrecStr + " " + tipoReciboGenerado, "Éxito", JOptionPane.INFORMATION_MESSAGE);
                pestanas.setSelectedIndex(2);

            } catch (Exception ex) {
                if (con != null) {
                    try {
                        con.rollback();
                    } catch (Exception ignored) {}
                    // Las tablas MyISAM ignoran rollback: los cargos nuevos sin recibo se retiran aquí.
                    for (int id : conAnualidad) {
                        try {
                            quitarAnualidad(con, cmbCia.getSelectedItem().toString(), cmbCC.getSelectedItem().toString(),
                                    txtCiclo.getText().trim(), txtMat.getText().trim(), id);
                        } catch (SQLException noRestaurado) {
                            ex.addSuppressed(noRestaurado);
                        }
                    }
                    for (CargoInsertado cargo : insertados) {
                        try {
                            if (retirarCargo(con, cmbCia.getSelectedItem().toString(), txtMat.getText().trim(), cargo.id()))
                                cargo.modelo().setValueAt(cargo.marca(), cargo.fila(), 5);
                        } catch (SQLException noRetirado) {
                            ex.addSuppressed(noRetirado);
                        }
                    }
                }
                JOptionPane.showMessageDialog(this, "Error al procesar el cobro: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            } finally {
                if (con != null) {
                    if (bloqueoFolio != null) {
                        try (PreparedStatement psUnlock = con.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                            psUnlock.setString(1, bloqueoFolio);
                            psUnlock.executeQuery();
                        } catch (Exception ignored) {}
                    }
                    try {
                        con.setAutoCommit(true);
                        con.close();
                    } catch (Exception ignored) {}
                }
            }
        });

        pestanas.addTab("Registro Conceptos", pnlConceptos);
        pestanas.addTab("Registro de Pago", pnlPagos);
        pestanas.addTab("Impresión de Recibo/Factura", pnlImpresion);

        this.add(pestanas);
        this.revalidate();
        this.repaint();
    }

    // =========================================================================
    // CONVERTIDOR DE NÚMEROS A LETRAS PARA COMPROBANTES FISCALES Y RECIBOS
    // =========================================================================
    private String convertirNumeroALetras(double cantidad) {
        long entero = (long) cantidad;
        int centavos = (int) Math.round((cantidad - entero) * 100);
        return (convertirEnteroALetras(entero) + " PESOS " + String.format("%02d", centavos) + "/100 MXN").toUpperCase();
    }

    private String convertirEnteroALetras(long n) {
        if (n == 0) return "CERO";
        if (n == 100) return "CIEN";
        if (n < 1000) {
            String[] centenas = {"", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS", "QUINIENTOS", "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS"};
            String[] decenas = {"", "DIEZ", "VEINTE", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA", "SETENTA", "OCHENTA", "NOVENTA"};
            String[] unidades = {"", "UN", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO", "NUEVE", "DIEZ", "ONCE", "DOCE", "TRECE", "CATORCE", "QUINCE", "DIECISEIS", "DIECISIETE", "DIECIOCHO", "DIECINUEVE", "VEINTE", "VEINTIUN", "VEINTIDOS", "VEINTITRES", "VEINTICUATRO", "VEINTICINCO", "VEINTISEIS", "VEINTISIETE", "VEINTIOCHO", "VEINTINUEVE"};

            int c = (int) (n / 100);
            int d = (int) (n % 100);

            if (d < 30) {
                return (centenas[c] + " " + unidades[d]).trim();
            } else {
                int dec = d / 10;
                int uni = d % 10;
                return (centenas[c] + " " + decenas[dec] + (uni > 0 ? " Y " + unidades[uni] : "")).trim();
            }
        }
        if (n < 1000000) {
            long miles = n / 1000;
            long resto = n % 1000;
            String strMiles = (miles == 1) ? "UN MIL" : convertirEnteroALetras(miles) + " MIL";
            return (strMiles + " " + (resto > 0 ? convertirEnteroALetras(resto) : "")).trim();
        }
        return String.valueOf(n);
    }

    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jPanel1 = new javax.swing.JPanel();
        jScrollPane1 = new javax.swing.JScrollPane();
        tblCOEscolar = new javax.swing.JTable();
        btnAddCEscolar = new javax.swing.JButton();
        btnEditCEscolar = new javax.swing.JButton();
        btnDeleteCEscolar = new javax.swing.JButton();

        jPanel1.setBackground(new java.awt.Color(255, 255, 255));

        tblCOEscolar.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {
                {null, null, null, null},
                {null, null, null, null},
                {null, null, null, null},
                {null, null, null, null}
            },
            new String [] {
                "Title 1", "Title 2", "Title 3", "Title 4"
            }
        ));
        jScrollPane1.setViewportView(tblCOEscolar);

        btnAddCEscolar.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        btnAddCEscolar.setForeground(new java.awt.Color(26, 61, 99));
        btnAddCEscolar.setIcon(new javax.swing.ImageIcon(getClass().getResource("/add.png"))); // NOI18N
        btnAddCEscolar.setText("Añadir");
        btnAddCEscolar.addActionListener(this::btnAddCEscolarActionPerformed);

        btnEditCEscolar.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        btnEditCEscolar.setForeground(new java.awt.Color(26, 61, 99));
        btnEditCEscolar.setIcon(new javax.swing.ImageIcon(getClass().getResource("/edit.png"))); // NOI18N
        btnEditCEscolar.setText("Editar");
        btnEditCEscolar.setMaximumSize(new java.awt.Dimension(93, 31));
        btnEditCEscolar.setMinimumSize(new java.awt.Dimension(93, 31));
        btnEditCEscolar.addActionListener(this::btnEditCEscolarActionPerformed);

        btnDeleteCEscolar.setFont(new java.awt.Font("Segoe UI", 1, 14)); // NOI18N
        btnDeleteCEscolar.setForeground(new java.awt.Color(26, 61, 99));
        btnDeleteCEscolar.setIcon(new javax.swing.ImageIcon(getClass().getResource("/delete.png"))); // NOI18N
        btnDeleteCEscolar.setText("Eliminar");
        btnDeleteCEscolar.addActionListener(this::btnDeleteCEscolarActionPerformed);

        javax.swing.GroupLayout jPanel1Layout = new javax.swing.GroupLayout(jPanel1);
        jPanel1.setLayout(jPanel1Layout);
        jPanel1Layout.setHorizontalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 750, Short.MAX_VALUE)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(btnAddCEscolar)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(btnEditCEscolar, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(btnDeleteCEscolar)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );
        jPanel1Layout.setVerticalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addComponent(jScrollPane1, javax.swing.GroupLayout.PREFERRED_SIZE, 350, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnAddCEscolar, javax.swing.GroupLayout.PREFERRED_SIZE, 44, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnEditCEscolar, javax.swing.GroupLayout.PREFERRED_SIZE, 44, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnDeleteCEscolar, javax.swing.GroupLayout.PREFERRED_SIZE, 44, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addGap(0, 24, Short.MAX_VALUE))
        );

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(this);
        this.setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jPanel1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jPanel1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
        );
    }// </editor-fold>//GEN-END:initComponents

    private void btnAddCEscolarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnAddCEscolarActionPerformed

    }//GEN-LAST:event_btnAddCEscolarActionPerformed

    private void btnEditCEscolarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnEditCEscolarActionPerformed

    }//GEN-LAST:event_btnEditCEscolarActionPerformed

    private void btnDeleteCEscolarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDeleteCEscolarActionPerformed

    }//GEN-LAST:event_btnDeleteCEscolarActionPerformed

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnAddCEscolar;
    private javax.swing.JButton btnDeleteCEscolar;
    private javax.swing.JButton btnEditCEscolar;
    private javax.swing.JPanel jPanel1;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JTable tblCOEscolar;
    // End of variables declaration//GEN-END:variables
}
