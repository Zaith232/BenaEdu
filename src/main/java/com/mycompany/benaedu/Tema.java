package com.mycompany.benaedu;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.intellijthemes.materialthemeuilite.FlatMTMaterialDarkerIJTheme;
import com.formdev.flatlaf.intellijthemes.materialthemeuilite.FlatMTMaterialLighterIJTheme;
import java.util.prefs.Preferences;

/** Único lugar donde se elige el tema; colores y formas viven en resources/com/mycompany/benaedu/tema. */
public final class Tema {
    private static final Preferences PREFERENCIAS = Preferences.userNodeForPackage(Tema.class);
    private static boolean registrado;

    private Tema() { }

    /** @return true si el usuario eligió el modo oscuro */
    public static boolean oscuro() {
        return PREFERENCIAS.getBoolean("oscuro", false);
    }

    /** Aplica el modo guardado; llamar antes de crear la primera ventana. */
    public static void aplicar() {
        aplicar(oscuro());
    }

    /** @param oscuro modo que se aplica sin guardarlo */
    public static void aplicar(boolean oscuro) {
        if (!registrado) {
            FlatLaf.registerCustomDefaultsSource("com.mycompany.benaedu.tema");
            registrado = true;
        }
        if (oscuro) FlatMTMaterialDarkerIJTheme.setup();
        else FlatMTMaterialLighterIJTheme.setup();
    }

    /** Cambia de modo, lo recuerda para la próxima vez y repinta las ventanas abiertas. */
    public static void alternar() {
        PREFERENCIAS.putBoolean("oscuro", !oscuro());
        aplicar();
        FlatLaf.updateUI();
    }
}
