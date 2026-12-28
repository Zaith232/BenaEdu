package com.mycompany.benaedu.views;

import com.mycompany.benaedu.db.ConDB;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;

/** Prueba qué recibos se consideran pendientes de facturar en un esquema desechable. */
public final class RecibosPendientesFacturarTest {
    private RecibosPendientesFacturarTest() { }

    /** Ejecuta la comprobación sin tocar recibos reales. */
    public static void main(String[] args) throws Exception {
        String url = System.getProperty("benaedu.auditoria.test.url");
        String esquema = "codex_recibos_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection con = url == null ? ConDB.getConnection() : DriverManager.getConnection(url, "root", "");
                var esquemaStmt = con.createStatement()) {
            String original = con.getCatalog();
            esquemaStmt.executeUpdate("CREATE DATABASE `" + esquema + "`");
            con.setCatalog(esquema);
            // El Statement conserva el catálogo con el que nace: debe crearse después de cambiarlo.
            try (var st = con.createStatement()) {
                st.executeUpdate("CREATE TABLE tgcc (CIA VARCHAR(5), CVE VARCHAR(5), DES1 VARCHAR(60))");
                st.executeUpdate("CREATE TABLE tesalum (MAT VARCHAR(15), RFC VARCHAR(20))");
                st.executeUpdate("CREATE TABLE tesralu (CIA VARCHAR(5), CC VARCHAR(5), CESC VARCHAR(6), MAT VARCHAR(15), "
                        + "NOMALU VARCHAR(90), NREC INT, TREC CHAR(2), FREC DATE, NFAC INT, IDCPT INT, NCPTO VARCHAR(10), "
                        + "DCPTO VARCHAR(40), CMON VARCHAR(6), IPAGMN DOUBLE, MCAN VARCHAR(6))");
                st.executeUpdate("CREATE TABLE tespalu (CIA VARCHAR(5), CC VARCHAR(5), NREC INT, TREC CHAR(2), "
                        + "FMAPAG VARCHAR(6), IMPMN DOUBLE, MCAN VARCHAR(6))");
                st.executeUpdate("INSERT INTO tgcc VALUES ('12','12100','JARDIN')");
                st.executeUpdate("INSERT INTO tesalum VALUES ('A','AAAA010101AAA'),('B','XAXX010101000'),('C','')");
                st.executeUpdate("INSERT INTO tesralu VALUES "
                        + "('12','12100','2627','A','ANA',1,'RO','2026-12-08',0,1,'COL','COLEGIATURA','MXP',1000,''),"
                        + "('12','12100','2627','A','ANA',1,'RO','2026-12-08',0,2,'CRED','CREDENCIAL','MXP',93.5,''),"
                        + "('12','12100','2627','A','ANA',1,'RP','2026-12-08',0,3,'CPF','CUOTA','MXP',50,''),"
                        + "('12','12100','2627','B','BETO',2,'RO','2026-12-22',NULL,4,'COL','COLEGIATURA','MXP',200,NULL),"
                        + "('12','12100','2627','C','CARLA',3,'RO','2026-12-01',0,5,'COL','COLEGIATURA','MXP',300,''),"
                        + "('12','12100','2627','A','ANA',4,'RO','2026-12-09',77,6,'COL','FACTURADO','MXP',400,''),"
                        + "('12','12100','2627','A','ANA',5,'RO','2026-12-09',0,7,'COL','CANCELADO','MXP',500,'FECHA'),"
                        + "('12','12100','2627','A','ANA',6,'RO','2026-11-30',0,8,'COL','OTRO MES','MXP',600,''),"
                        + "('12','12200','2627','A','ANA',7,'RO','2026-12-09',0,9,'COL','OTRO CENTRO','MXP',700,'')");
                st.executeUpdate("INSERT INTO tespalu VALUES ('12','12100',1,'RO','EF',1000,''),('12','12100',1,'RO','TD',93.5,''),"
                        + "('12','12100',1,'RP','EF',50,''),('12','12100',1,'RO','CH',9,'CHD')");

                exigir(folios(con, "", true, false).equals(List.of(1)), "Con Inf. Fiscal debe omitir RFC vacío y genérico");
                exigir(folios(con, "", false, false).equals(List.of(3, 1, 2)), "Todos debe omitir facturados, cancelados, RP y otros periodos");
                exigir(folios(con, "beto", false, false).equals(List.of(2)), "No se encontró por nombre");
                exigir(folios(con, "C", false, false).equals(List.of(3)), "No se encontró por matrícula");
                exigir(folios(con, "", true, true).equals(List.of(1, 1)), "El formato detallado debe traer cada concepto");
                Object[] recibo = Recibos_Pendientes_Facturar.consultar(con, filtro("", true), false).getFirst();
                exigir(((Number) recibo[9]).doubleValue() == 1093.5, "El importe no suma los conceptos del recibo");
                exigir("08/12/2026".equals(recibo[7]), "Fecha incorrecta: " + recibo[7]);
                exigir(Recibos_Pendientes_Facturar.conceptos(con, "12", "12100", 1, "RO").size() == 2, "Se mezclaron conceptos RO y RP");
                Object[] pagos = Recibos_Pendientes_Facturar.formasPago(con, "12", "12100", 1, "RO");
                double[] esperados = {1000, 0, 0, 93.5, 0, 1093.5};
                for (int i = 0; i < esperados.length; i++) {
                    exigir(((Number) pagos[i]).doubleValue() == esperados[i], "Forma de pago incorrecta: " + i);
                }
            } finally {
                con.setCatalog(original);
                esquemaStmt.executeUpdate("DROP DATABASE `" + esquema + "`");
            }
        }
        System.out.println("OK: recibos pendientes, información fiscal, conceptos y formas de pago.");
    }

    private static Recibos_Pendientes_Facturar.Filtro filtro(String alumno, boolean fiscal) {
        return new Recibos_Pendientes_Facturar.Filtro("12", "12100", alumno, java.sql.Date.valueOf("2026-12-01"),
                java.sql.Date.valueOf("2026-12-22"), fiscal);
    }

    private static List<Integer> folios(Connection con, String alumno, boolean fiscal, boolean detallado) throws Exception {
        return Recibos_Pendientes_Facturar.consultar(con, filtro(alumno, fiscal), detallado).stream()
                .map(f -> ((Number) f[detallado ? 2 : 5]).intValue()).toList();
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
