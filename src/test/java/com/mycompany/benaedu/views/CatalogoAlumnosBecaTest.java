package com.mycompany.benaedu.views;

import com.mycompany.benaedu.db.ConDB;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/** Regresión: al quitar o cambiar la beca, solo las colegiaturas sin pagos se recalculan. */
public final class CatalogoAlumnosBecaTest {
    private CatalogoAlumnosBecaTest() { }

    /** Usa tablas temporales que ocultan a las reales solo en esta conexión. */
    public static void main(String[] args) throws Exception {
        try (Connection con = ConDB.getConnection(); Statement st = con.createStatement()) {
            st.execute("CREATE TEMPORARY TABLE tesbede (CBECA VARCHAR(20), TCPTO CHAR(20), PDSC DOUBLE, FVINI DATE, FVFIN DATE)");
            st.execute("INSERT INTO tesbede VALUES ('CS10','C',10,'2006-01-01','2035-07-31')");
            st.execute("CREATE TEMPORARY TABLE tescalu (CIA VARCHAR(20), CESC VARCHAR(20), MAT VARCHAR(20), IDCPT INT, "
                    + "TCPTO VARCHAR(20), IMPMN DOUBLE, PDSC DOUBLE, IDSCMN DOUBLE, IRECMN DOUBLE, CBECA VARCHAR(20), "
                    + "TBECA CHAR(20), PBEC DOUBLE, IBECMN DOUBLE, IMPTMN DOUBLE, IPAGMN DOUBLE, IPENMN DOUBLE, "
                    + "MCAN VARCHAR(20), USER VARCHAR(20), FEAC DATE, HOAC VARCHAR(20))");
            // 1 pendiente con beca, 2 ya pagada, 3 cancelada, 4 inscripción (no lleva beca de colegiatura).
            st.execute("INSERT INTO tescalu (CIA,CESC,MAT,IDCPT,TCPTO,IMPMN,PDSC,IDSCMN,IRECMN,CBECA,TBECA,PBEC,IBECMN,IMPTMN,IPAGMN,IPENMN,MCAN) VALUES "
                    + "('12','2627','T1',1,'C',3605,0,0,0,'CS10','B',10,361,3244,0,3244,''),"
                    + "('12','2627','T1',2,'C',3605,0,0,0,'CS10','B',10,361,3244,3244,0,''),"
                    + "('12','2627','T1',3,'C',3605,0,0,0,'CS10','B',10,361,3244,0,3244,'S'),"
                    + "('12','2627','T1',4,'I',5000,0,0,0,'CS10','B',0,0,5000,0,5000,'')");

            igual(1, Catalogo_Alumnos.recalcularBecaCargosPendientes(con, "12", "2627", "T1", "", "B", "prueba"));
            total(st, 1, 3605, "");
            total(st, 2, 3244, "CS10");
            total(st, 3, 3244, "CS10");
            total(st, 4, 5000, "CS10");

            igual(1, Catalogo_Alumnos.recalcularBecaCargosPendientes(con, "12", "2627", "T1", "CS10", "B", "prueba"));
            total(st, 1, 3244, "CS10");
        }
        System.out.println("OK: la beca se recalcula solo en colegiaturas pendientes sin pagos.");
    }

    private static void total(Statement st, int id, double esperado, String beca) throws Exception {
        try (ResultSet rs = st.executeQuery("SELECT IMPTMN,IPENMN,IPAGMN,CBECA,IMPMN-IDSCMN-IBECMN FROM tescalu WHERE IDCPT=" + id)) {
            rs.next();
            double pendienteEsperado = rs.getDouble(3) > 0 ? 0 : esperado;
            if (rs.getDouble(1) != esperado || rs.getDouble(2) != pendienteEsperado || !beca.equals(rs.getString(4))
                    || Math.abs(rs.getDouble(5) - esperado) > 0.001) {
                throw new AssertionError("Cargo " + id + ": total " + rs.getDouble(1) + ", pendiente " + rs.getDouble(2)
                        + ", beca " + rs.getString(4));
            }
        }
    }

    private static void igual(int esperado, int actual) {
        if (esperado != actual) throw new AssertionError("Esperado " + esperado + "; obtenido " + actual);
    }
}
