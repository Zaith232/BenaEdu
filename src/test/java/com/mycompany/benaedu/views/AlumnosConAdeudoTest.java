package com.mycompany.benaedu.views;

import com.mycompany.benaedu.db.ConDB;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;

/** Prueba qué alumnos se consideran deudores en un esquema desechable. */
public final class AlumnosConAdeudoTest {
    private AlumnosConAdeudoTest() { }

    /** Ejecuta la comprobación sin tocar cargos reales. */
    public static void main(String[] args) throws Exception {
        var modelo = new javax.swing.table.DefaultTableModel(new Object[][]{{"0123", "PEÑA (LOPEZ) ANA"}, {"0456", "LOPEZ RUIZ BETO"}},
                new String[]{"Matrícula", "Alumno"});
        var orden = new javax.swing.table.TableRowSorter<>(modelo);
        for (var caso : java.util.Map.of("", 2, "lop", 2, "ana peña", 1, "045", 1, "(lo", 1, "ana ruiz", 0).entrySet()) {
            orden.setRowFilter(Alumnos_Con_Adeudo.filtroTexto(caso.getKey()));
            exigir(orden.getViewRowCount() == caso.getValue(), "Sugerencias incorrectas para: " + caso.getKey());
        }
        String url = System.getProperty("benaedu.auditoria.test.url");
        String esquema = "codex_adeudos_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection con = url == null ? ConDB.getConnection() : DriverManager.getConnection(url, "root", "");
                var esquemaStmt = con.createStatement()) {
            String original = con.getCatalog();
            esquemaStmt.executeUpdate("CREATE DATABASE `" + esquema + "`");
            con.setCatalog(esquema);
            // El Statement conserva el catálogo con el que nace: debe crearse después de cambiarlo.
            try (var st = con.createStatement()) {
                st.executeUpdate("CREATE TABLE tesalum (MAT VARCHAR(15), NOMCOM VARCHAR(90), APATE VARCHAR(30), "
                        + "AMATE VARCHAR(30), NOMA VARCHAR(30), TEL VARCHAR(20))");
                st.executeUpdate("CREATE TABLE tescalu (CIA VARCHAR(5), CC VARCHAR(5), CESC VARCHAR(6), MAT VARCHAR(15), "
                        + "SECC VARCHAR(5), GRADO VARCHAR(5), IDCPT INT, NCPTO VARCHAR(10), DCPTO VARCHAR(40), "
                        + "FVEN DATE, IPENMN DOUBLE, MCAN VARCHAR(6))");
                st.executeUpdate("INSERT INTO tesalum VALUES ('A','ANA','','','','555'),('B','','BRAVO','DIAZ','BETO',NULL),"
                        + "('C','CARLA','','','',''),('D','DORA','','','','')");
                st.executeUpdate("INSERT INTO tescalu VALUES "
                        + "('12','12100','2526','A','JAR','3',1,'COL','VENCIDO',CURDATE()-INTERVAL 40 DAY,1000,''),"
                        + "('12','12200','2627','A','PRI','1',2,'COL','VENCIDO',CURDATE()-INTERVAL 10 DAY,93.5,NULL),"
                        + "('12','12200','2627','A','PRI','1',3,'COL','POR VENCER',CURDATE()+INTERVAL 20 DAY,500,''),"
                        + "('12','12200','2627','B','PRI','2',4,'COL','VENCE HOY',CURDATE(),200,''),"
                        + "('12','12200','2627','C','PRI','2',5,'COL','PAGADO',CURDATE()-INTERVAL 5 DAY,0,''),"
                        + "('12','12200','2627','C','PRI','2',6,'SAF','A FAVOR',CURDATE()-INTERVAL 5 DAY,-300,''),"
                        + "('12','12200','2627','D','PRI','2',7,'COL','CANCELADO',CURDATE()-INTERVAL 5 DAY,400,'CAN')");

                exigir(alumnos(con, "", "", "", true).equals(List.of("A")), "Solo vencido debe omitir lo que vence hoy o después, pagado y cancelado");
                exigir(alumnos(con, "", "", "", false).equals(List.of("A", "B")), "Todo lo pendiente debe incluir lo no vencido");
                exigir(alumnos(con, "", "", "bravo", false).equals(List.of("B")), "No se encontró por nombre");
                exigir(alumnos(con, "12100", "", "", false).equals(List.of("A")), "No se filtró por centro de costos");
                exigir(alumnos(con, "", "2526", "", false).equals(List.of("A")), "No se filtró por ciclo");

                Object[] ana = Alumnos_Con_Adeudo.consultar(con, filtro("", "", "", true), false).getFirst();
                exigir("PRI".equals(ana[2]) && "1".equals(ana[3]), "La sección y el grado deben ser los más recientes");
                exigir(((Number) ana[5]).intValue() == 2 && ((Number) ana[7]).intValue() == 40, "Cargos o días de atraso incorrectos");
                exigir(((Number) ana[8]).doubleValue() == 1093.5, "El adeudo no suma los cargos vencidos");
                exigir(Alumnos_Con_Adeudo.consultar(con, filtro("", "", "", false), true).size() == 4, "El detalle debe traer cada cargo");
            } finally {
                con.setCatalog(original);
                esquemaStmt.executeUpdate("DROP DATABASE `" + esquema + "`");
            }
        }
        System.out.println("OK: adeudos vencidos y pendientes, filtros, totales y detalle.");
    }

    private static Alumnos_Con_Adeudo.Filtro filtro(String cc, String ciclo, String alumno, boolean vencido) {
        return new Alumnos_Con_Adeudo.Filtro("12", cc, ciclo, alumno, vencido);
    }

    private static List<Object> alumnos(Connection con, String cc, String ciclo, String alumno, boolean vencido) throws Exception {
        return Alumnos_Con_Adeudo.consultar(con, filtro(cc, ciclo, alumno, vencido), false).stream().map(f -> f[0]).toList();
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
