package com.mycompany.benaedu.views;

import com.mycompany.benaedu.db.ConDB;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

/** Prueba la forma de pago SAT que FEL escribe en el TXT, en un esquema desechable. */
public final class FelFormaPagoTest {
    private FelFormaPagoTest() { }

    /** Ejecuta la comprobación sin tocar pagos reales. */
    public static void main(String[] args) throws Exception {
        String url = System.getProperty("benaedu.auditoria.test.url");
        String esquema = "codex_fel_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection con = url == null ? ConDB.getConnection() : DriverManager.getConnection(url, "root", "");
                var esquemaStmt = con.createStatement()) {
            String original = con.getCatalog();
            esquemaStmt.executeUpdate("CREATE DATABASE `" + esquema + "`");
            con.setCatalog(esquema);
            // El Statement conserva el catálogo con el que nace: debe crearse después de cambiarlo.
            try (var st = con.createStatement()) {
                st.executeUpdate("CREATE TABLE tmclas (TBL VARCHAR(6), CVE VARCHAR(6), DES VARCHAR(60))");
                st.executeUpdate("CREATE TABLE tespalu (CIA VARCHAR(5), NREC INT, TREC CHAR(2), FMAPAG VARCHAR(6), IMPMN DOUBLE, MCAN VARCHAR(6))");
                st.executeUpdate("INSERT INTO tmclas VALUES ('IPAG','EF','01-EFECTIVO'),('IPAG','DB','01-EFECTIVO'),"
                        + "('IPAG','TE','03-TRANSFERENCIA'),('IPAG','TD','28-TARJETA DEBITO'),('OTRA','TD','99-OTRA')");
                st.executeUpdate("INSERT INTO tespalu VALUES ('12',1,'RO','TD',100,''),('12',1,'RP','EF',900,''),"
                        + "('12',2,'RO','TE',500,NULL),('12',2,'RO','EF',300,''),('12',2,'RO','DB',300,''),"
                        + "('12',3,'RO','TE',500,'CCI'),('12',4,'RO','XX',500,'')");
                exigir("28", con, "1"); // No toma el RP del mismo folio.
                exigir("01", con, "2"); // Efectivo y depósito suman 600 y superan la transferencia.
                for (String sinPago : new String[]{"3", "4", "5"}) {
                    String forma;
                    try { forma = FEL.formaPagoSat(con, "12", sinPago, "RO"); }
                    catch (SQLException esperado) { continue; }
                    throw new AssertionError("El recibo " + sinPago + " no debía facturarse con forma " + forma);
                }
            } finally {
                con.setCatalog(original);
                esquemaStmt.executeUpdate("DROP DATABASE `" + esquema + "`");
            }
        }
        System.out.println("OK: forma de pago SAT por recibo, pagos mixtos y recibos sin pago.");
    }

    private static void exigir(String esperada, Connection con, String nrec) throws SQLException {
        String forma = FEL.formaPagoSat(con, "12", nrec, "RO");
        if (!esperada.equals(forma)) throw new AssertionError("Recibo " + nrec + ": se esperaba " + esperada + " y fue " + forma);
    }
}
