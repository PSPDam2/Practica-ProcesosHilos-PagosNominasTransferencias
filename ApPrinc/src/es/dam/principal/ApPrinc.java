package es.dam.principal;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Scanner;

/*
 * Clase ApPrinc (programa principal)
 *
 * Qué hace: pregunta los datos al usuario, lanza primero la SubApProcFT y después la SubApGenFT,
 * y les pasa los datos por su entrada estándar. Si la SubApGenFT falla, para la SubApProcFT.
 * Si todo va bien, enseña por pantalla lo que cuenta la SubApProcFT.
 *
 * Constructor: ninguno, todo son métodos estáticos. El main puede recibir 2 argumentos opcionales
 * con las carpetas de clases compiladas (por defecto ../SubApGenFT/bin y ../SubApProcFT/bin).
 *
 * Salidas (código de estado):
 *    0 -> todo correcto
 *   -1 -> falló la SubApProcFT (procesar el fichero)
 *   -2 -> falló la SubApGenFT (generar el fichero)
 *   -3 -> no se pudo preparar la carpeta
 */
public class ApPrinc {

    // Códigos de salida
    public static final int SALIDA_OK = 0;
    public static final int SALIDA_FALLO_PROCESAR = -1;
    public static final int SALIDA_FALLO_GENERAR = -2;
    public static final int SALIDA_FALLO_PREPARAR = -3;

    // Valores por defecto si el usuario pulsa enter
    private static final String NOMBRE_POR_DEFECTO = "transfer_data";
    private static final String RUTA_POR_DEFECTO = "./home/pruebas/";

    private static final String FICHERO_BLOQUEO = "transferencias.bloqueo";

    // Clases que se lanzan como procesos y dónde están compiladas
    private static final String CLASE_GENERADOR = "es.dam.genft.GeneradorFT";
    private static final String CLASE_PROCESADOR = "es.dam.procft.ProcesadorFT";
    private static final String CLASES_GENERADOR_POR_DEFECTO = "../SubApGenFT/bin";
    private static final String CLASES_PROCESADOR_POR_DEFECTO = "../SubApProcFT/bin";

    /*
     * main: llama a ejecutar() y termina con el código que devuelva.
     * Recibe: args (opcional, carpetas de clases del generador y del procesador).
     */
    public static void main(String[] args) {
        // UTF-8 para que las tildes se vean bien
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));

        String clasesGenerador = args.length > 0 ? args[0] : CLASES_GENERADOR_POR_DEFECTO;
        String clasesProcesador = args.length > 1 ? args[1] : CLASES_PROCESADOR_POR_DEFECTO;

        int codigo = ejecutar(clasesGenerador, clasesProcesador);
        System.out.println("Valor de salida de ApPrinc: " + codigo);
        System.exit(codigo);
    }

    /*
     * ejecutar: hace todos los pasos del programa.
     * Recibe: dónde están las clases compiladas del generador y del procesador.
     * Devuelve: el código de salida.
     */
    private static int ejecutar(String clasesGenerador, String clasesProcesador) {
        // 1) Preguntar los datos
        Scanner teclado = new Scanner(System.in, StandardCharsets.UTF_8);

        System.out.print("Dime el nombre del fichero a generar (enter = " + NOMBRE_POR_DEFECTO + "): ");
        String nombre = teclado.nextLine().trim();
        if (nombre.isEmpty()) {
            nombre = NOMBRE_POR_DEFECTO;
        }

        System.out.print("Dime la ruta donde lo guardo (enter = " + RUTA_POR_DEFECTO + "): ");
        String ruta = teclado.nextLine().trim();
        if (ruta.isEmpty()) {
            ruta = RUTA_POR_DEFECTO;
        }

        int numTransferencias = pedirNumeroPositivo(teclado, "Dime el número de transferencias a generar: ");
        int numHilos = pedirNumeroPositivo(teclado, "Dime el número de hilos con el que procesar el fichero: ");

        // 2) Crear la carpeta y borrar restos de otras ejecuciones
        Path carpeta = Paths.get(ruta);
        try {
            Files.createDirectories(carpeta);
            Files.deleteIfExists(carpeta.resolve(nombre));
            Files.deleteIfExists(carpeta.resolve(FICHERO_BLOQUEO));
        } catch (IOException e) {
            System.err.println("No pude preparar la carpeta '" + ruta + "': " + e.getMessage());
            return SALIDA_FALLO_PREPARAR;
        }

        // Datos que se mandan a cada proceso, una línea cada uno
        String[] datosProcesador = { ruta, nombre, String.valueOf(numTransferencias), String.valueOf(numHilos) };
        String[] datosGenerador = { ruta, nombre, String.valueOf(numTransferencias) };

        Process procesador = null;
        Process generador = null;
        try {
            // 3) Lanzar primero la SubApProcFT (se queda esperando el fichero)
            ProcessBuilder pbProcesador = crearProceso(clasesProcesador, CLASE_PROCESADOR);
            pbProcesador.redirectErrorStream(true); // mezclamos errores y salida normal
            procesador = pbProcesador.start();
            enviarDatos(procesador, datosProcesador);

            // 4) Lanzar después la SubApGenFT (su salida va directa a la consola)
            ProcessBuilder pbGenerador = crearProceso(clasesGenerador, CLASE_GENERADOR);
            pbGenerador.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pbGenerador.redirectError(ProcessBuilder.Redirect.INHERIT);
            generador = pbGenerador.start();
            enviarDatos(generador, datosGenerador);

            // 5) Esperar al generador y mirar cómo acabó
            int salidaGenerador = generador.waitFor();
            System.out.println("Valor de salida de SubApGenFT: " + salidaGenerador);

            if (salidaGenerador != 0) {
                // Falló: paramos al procesador, que se quedaría esperando un fichero que no llega
                System.out.println("La SubApGenFT ha fallado (código " + salidaGenerador
                        + "). Detengo la SubApProcFT porque no hay fichero que procesar.");
                procesador.destroy();
                procesador.waitFor();
                return SALIDA_FALLO_GENERAR;
            }

            // 6) Todo bien: mostramos lo que cuenta el procesador
            try (BufferedReader salida = new BufferedReader(
                    new InputStreamReader(procesador.getInputStream(), StandardCharsets.UTF_8))) {
                String linea;
                while ((linea = salida.readLine()) != null) {
                    System.out.println(linea);
                }
            }

            int salidaProcesador = procesador.waitFor();
            System.out.println("Valor de salida de SubApProcFT: " + salidaProcesador);
            if (salidaProcesador != 0) {
                System.out.println("La SubApProcFT ha fallado al procesar el fichero de transferencias.");
                return SALIDA_FALLO_PROCESAR;
            }
            return SALIDA_OK;

        } catch (IOException e) {
            System.err.println("Error lanzando o hablando con una subaplicación: " + e.getMessage());
            if (procesador != null) {
                procesador.destroy();
            }
            return generador == null ? SALIDA_FALLO_GENERAR : SALIDA_FALLO_PROCESAR;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Me han interrumpido mientras esperaba a las subaplicaciones.");
            if (procesador != null) {
                procesador.destroy();
            }
            if (generador != null) {
                generador.destroy();
            }
            return SALIDA_FALLO_PROCESAR;
        }
    }

    /*
     * pedirNumeroPositivo: pregunta un número y repite hasta que sea un entero mayor que 0.
     * Recibe: el Scanner y el texto de la pregunta.
     * Devuelve: el número que escribió el usuario.
     */
    private static int pedirNumeroPositivo(Scanner teclado, String pregunta) {
        while (true) {
            System.out.print(pregunta);
            String texto = teclado.nextLine().trim();
            try {
                int numero = Integer.parseInt(texto);
                if (numero > 0) {
                    return numero;
                }
                System.out.println("   Tiene que ser mayor que 0, prueba otra vez.");
            } catch (NumberFormatException e) {
                System.out.println("   Eso no es un número entero, prueba otra vez.");
            }
        }
    }

    /*
     * crearProceso: prepara el comando "java -cp <carpeta> <clase>" para lanzar una subaplicación.
     * Recibe: la carpeta con los .class y el nombre completo de la clase con main.
     * Devuelve: el ProcessBuilder listo para hacer start().
     */
    private static ProcessBuilder crearProceso(String carpetaClases, String clase) {
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        return new ProcessBuilder(java, "-cp", carpetaClases, clase);
    }

    /*
     * enviarDatos: manda cada dato en una línea por la entrada estándar del proceso y la cierra
     * (así el otro programa sabe que no hay más). Usa UTF-8 por las tildes.
     * Recibe: el proceso y las líneas a mandar.
     */
    private static void enviarDatos(Process proceso, String[] lineas) throws IOException {
        try (BufferedWriter escritor = new BufferedWriter(
                new OutputStreamWriter(proceso.getOutputStream(), StandardCharsets.UTF_8))) {
            for (String linea : lineas) {
                escritor.write(linea);
                escritor.newLine();
            }
        }
    }
}
