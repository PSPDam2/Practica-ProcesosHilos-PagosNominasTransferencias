package es.dam.genft;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Random;

/*
 * Clase GeneradorFT (SubApGenFT)
 *
 * Qué hace: simula que la empresa manda al banco el fichero de transferencias. Espera de 1 a 5
 * segundos, tira un "dado" (si sale 30 o menos, el fichero "sale mal") y, si todo va bien, escribe
 * el fichero con una transferencia por línea (cuenta;importe). Mientras escribe, crea un fichero
 * de bloqueo para que la SubApProcFT no lo lea a medias.
 *
 * Constructor: ninguno. Los datos llegan por la entrada estándar, uno por línea y en este orden:
 * ruta de la carpeta, nombre del fichero y número de transferencias.
 *
 * Salidas (código de estado):
 *   0 -> correcto
 *   1 -> el fichero "se generó con errores" (dado <= 30)
 *   2 -> error de entrada/salida al crear o escribir el fichero
 *   3 -> datos de entrada no válidos
 *   4 -> el programa fue interrumpido
 */
public class GeneradorFT {

    // Códigos de salida
    public static final int SALIDA_OK = 0;
    public static final int SALIDA_FICHERO_CON_ERRORES = 1;
    public static final int SALIDA_ERROR_ES = 2;
    public static final int SALIDA_DATOS_MALOS = 3;
    public static final int SALIDA_INTERRUMPIDO = 4;

    public static final String NOMBRE_BLOQUEO = "transferencias.bloqueo";

    private static final int UMBRAL_ERROR = 30;                 // dado <= 30 -> falla
    private static final int PAUSA_ENTRE_TRANSFERENCIAS_MS = 10;

    private static final Random aleatorio = new Random();

    /* main: llama a ejecutar() y termina con el código que devuelva. Recibe args (no se usan). */
    public static void main(String[] args) {
        // UTF-8 para que las tildes no se rompan entre programas
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));

        System.exit(ejecutar());
    }

    /* ejecutar: hace todo el trabajo del programa. Devuelve el código de salida. */
    private static int ejecutar() {
        // 1) Esperar entre 1 y 5 segundos
        try {
            Thread.sleep(1000 + aleatorio.nextInt(4001));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("GeneradorFT: me han interrumpido mientras esperaba.");
            return SALIDA_INTERRUMPIDO;
        }

        // 2) Dado del 1 al 100: si sale 30 o menos, el fichero "salió mal"
        int dado = aleatorio.nextInt(100) + 1;
        if (dado <= UMBRAL_ERROR) {
            System.out.println("GeneradorFT: el fichero de transferencias se ha generado con errores (dado = " + dado + ").");
            return SALIDA_FICHERO_CON_ERRORES;
        }

        // 3) Leer los datos de la entrada estándar
        String ruta;
        String nombre;
        int numTransferencias;
        try {
            BufferedReader entrada = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            ruta = entrada.readLine();
            nombre = entrada.readLine();
            String textoNumero = entrada.readLine();

            if (ruta == null || nombre == null || textoNumero == null) {
                System.err.println("GeneradorFT: faltan datos en la entrada estándar.");
                return SALIDA_DATOS_MALOS;
            }
            numTransferencias = Integer.parseInt(textoNumero.trim());
            if (numTransferencias <= 0 || nombre.isBlank()) {
                System.err.println("GeneradorFT: datos no válidos.");
                return SALIDA_DATOS_MALOS;
            }
        } catch (NumberFormatException e) {
            System.err.println("GeneradorFT: el número de transferencias no es válido.");
            return SALIDA_DATOS_MALOS;
        } catch (IOException e) {
            System.err.println("GeneradorFT: no pude leer la entrada estándar: " + e.getMessage());
            return SALIDA_ERROR_ES;
        }

        Path carpeta = Paths.get(ruta);
        Path ficheroTransferencias = carpeta.resolve(nombre);
        Path ficheroBloqueo = carpeta.resolve(NOMBRE_BLOQUEO);

        try {
            // 4) Primero el bloqueo, para avisar de que todavía estoy escribiendo
            Files.createFile(ficheroBloqueo);

            // 5) Crear el fichero solo si no existe (CREATE_NEW da error si ya estaba)
            try (BufferedWriter escritor = Files.newBufferedWriter(ficheroTransferencias,
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW)) {

                for (int i = 0; i < numTransferencias; i++) {
                    escritor.write(crearLineaTransferencia());
                    escritor.newLine();

                    // 10 ms entre transferencias (después de la última no hace falta)
                    if (i < numTransferencias - 1) {
                        Thread.sleep(PAUSA_ENTRE_TRANSFERENCIAS_MS);
                    }
                }
            } // aquí se cierra el fichero solo

            // 6) Fichero terminado: quitamos el bloqueo
            Files.delete(ficheroBloqueo);

        } catch (IOException e) {
            // Si falla, NO borro el bloqueo a propósito: así nadie lee un fichero a medias
            System.err.println("GeneradorFT: error de entrada/salida creando el fichero: " + e);
            return SALIDA_ERROR_ES;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("GeneradorFT: me han interrumpido mientras escribía.");
            return SALIDA_INTERRUMPIDO;
        }

        System.out.println("GeneradorFT: fichero de transferencias generado con " + numTransferencias + " transferencias.");
        return SALIDA_OK;
    }

    /*
     * crearLineaTransferencia: se inventa una transferencia.
     * Devuelve: una línea "cuenta;importe", por ejemplo "262198823;2755.23".
     * La cuenta empieza por 1 o 2 y tiene 8 dígitos más (de 10000000 a 99999999).
     * El importe va de 1500 a 3000 con 2 decimales.
     */
    private static String crearLineaTransferencia() {
        int primerDigito = 1 + aleatorio.nextInt(2);
        int restoCuenta = 10000000 + aleatorio.nextInt(90000000);
        String cuenta = primerDigito + "" + restoCuenta;

        double importe = 1500 + aleatorio.nextDouble() * 1500;
        importe = Math.round(importe * 100) / 100.0; // redondeo a 2 decimales

        // Locale.US para que el decimal sea un punto
        return cuenta + ";" + String.format(Locale.US, "%.2f", importe);
    }
}
