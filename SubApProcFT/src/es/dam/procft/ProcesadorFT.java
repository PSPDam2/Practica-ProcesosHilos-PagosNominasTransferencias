package es.dam.procft;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/*
 * Clase ProcesadorFT (SubApProcFT)
 *
 * Qué hace: simula el programa del banco que procesa el fichero de transferencias.
 * Espera a que el fichero esté listo, lo lee a una lista, calcula un saldo aleatorio para la
 * empresa, lo procesa entre varios hilos (ExecutorService) y escribe el informe final.
 *
 * Constructor: ninguno. Los datos llegan por la entrada estándar, uno por línea y en este orden:
 * ruta, nombre del fichero, número de transferencias y número de hilos.
 *
 * Salidas (código de estado):
 *   0 -> correcto
 *   1 -> datos de entrada no válidos
 *   2 -> error de entrada/salida
 *   3 -> interrumpido
 *   4 -> algún hilo falló
 * También crea los ficheros transferencias_internas, transferencias_externas y
 * transferencias_sin_saldo, y escribe por pantalla lo que pasa y el informe final.
 */
public class ProcesadorFT {

    // Códigos de salida
    public static final int SALIDA_OK = 0;
    public static final int SALIDA_DATOS_MALOS = 1;
    public static final int SALIDA_ERROR_ES = 2;
    public static final int SALIDA_INTERRUMPIDO = 3;
    public static final int SALIDA_FALLO_HILO = 4;

    public static final String NOMBRE_BLOQUEO = "transferencias.bloqueo";

    private static final int ESPERA_COMPROBACION_MS = 1000; // cada cuánto miramos si el fichero está listo

    /* main: llama a ejecutar() y termina con el código que devuelva. Recibe args (no se usan). */
    public static void main(String[] args) {
        // UTF-8 para que las tildes no se rompan entre programas
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));

        System.exit(ejecutar());
    }

    /* ejecutar: hace todo el trabajo paso a paso. Devuelve el código de salida. */
    private static int ejecutar() {
        // 1) Leer los datos de la entrada estándar
        String ruta;
        String nombre;
        int numTransferencias;
        int numHilos;
        try {
            BufferedReader entrada = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            ruta = entrada.readLine();
            nombre = entrada.readLine();
            String textoTransferencias = entrada.readLine();
            String textoHilos = entrada.readLine();

            if (ruta == null || nombre == null || textoTransferencias == null || textoHilos == null) {
                System.err.println("ProcesadorFT: faltan datos en la entrada estándar.");
                return SALIDA_DATOS_MALOS;
            }
            numTransferencias = Integer.parseInt(textoTransferencias.trim());
            numHilos = Integer.parseInt(textoHilos.trim());

            if (nombre.isBlank() || numTransferencias <= 0 || numHilos <= 0) {
                System.err.println("ProcesadorFT: datos no válidos.");
                return SALIDA_DATOS_MALOS;
            }
        } catch (NumberFormatException e) {
            System.err.println("ProcesadorFT: el número de transferencias o de hilos no es válido.");
            return SALIDA_DATOS_MALOS;
        } catch (IOException e) {
            System.err.println("ProcesadorFT: no pude leer la entrada estándar: " + e.getMessage());
            return SALIDA_ERROR_ES;
        }

        Path carpeta = Paths.get(ruta);
        Path ficheroTransferencias = carpeta.resolve(nombre);
        Path ficheroBloqueo = carpeta.resolve(NOMBRE_BLOQUEO);

        try {
            // 2) Esperar a que el fichero esté listo
            esperarFichero(ficheroTransferencias, ficheroBloqueo);

            // 3) Leer el fichero a memoria
            List<Transferencia> transferencias = leerTransferencias(ficheroTransferencias);
            if (transferencias.size() != numTransferencias) {
                System.out.println("Aviso: se esperaban " + numTransferencias + " transferencias y el fichero tiene "
                        + transferencias.size() + ".");
            }

            // 4) Saldo inicial = aleatorio(1500, 2700) x número de transferencias
            Random aleatorio = new Random();
            double mediaPorTransferencia = 1500 + aleatorio.nextDouble() * 1200;
            mediaPorTransferencia = Math.round(mediaPorTransferencia * 100) / 100.0;
            double saldoInicial = Math.round(mediaPorTransferencia * numTransferencias * 100) / 100.0;

            double importeTotal = 0;
            for (Transferencia t : transferencias) {
                importeTotal += t.getImporte();
            }
            System.out.printf(Locale.US, "Importe total de las transferencias = %.2f €%n", importeTotal);
            System.out.printf(Locale.US, "El saldo de la cuenta de la empresa es: %.2f €%n", saldoInicial);

            // 5) Procesar con el pool de hilos
            DatosCompartidos datos = new DatosCompartidos(transferencias, saldoInicial, carpeta);
            List<HiloProcesador> hilos = new ArrayList<>();
            int resultado = procesarConHilos(datos, hilos, numHilos);

            // 6) Cerrar los ficheros (los hilos ya han terminado)
            datos.cerrarFicheros();

            if (resultado != SALIDA_OK) {
                return resultado;
            }

            // 7) Informe final
            escribirInforme(hilos, datos.getSaldo());
            return SALIDA_OK;

        } catch (IOException e) {
            System.err.println("ProcesadorFT: error de entrada/salida: " + e);
            return SALIDA_ERROR_ES;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("ProcesadorFT: me han interrumpido.");
            return SALIDA_INTERRUMPIDO;
        }
    }

    /*
     * esperarFichero: espera (sin límite) hasta que exista el fichero de transferencias y ya no
     * exista el de bloqueo.
     * Se mira primero el fichero y después el bloqueo: el generador crea el bloqueo ANTES que el
     * fichero, así que si vemos el fichero y no hay bloqueo, es que ya terminó de escribirlo.
     * Recibe: el fichero de transferencias y el de bloqueo.
     */
    private static void esperarFichero(Path fichero, Path bloqueo) throws InterruptedException {
        while (true) {
            if (Files.exists(fichero) && !Files.exists(bloqueo)) {
                return;
            }
            Thread.sleep(ESPERA_COMPROBACION_MS); // probamos otra vez en 1 segundo
        }
    }

    /*
     * leerTransferencias: lee el fichero y convierte cada línea "cuenta;importe" en una Transferencia.
     * Recibe: el fichero de transferencias.
     * Devuelve: la lista de transferencias.
     * Lanza IOException si no se puede leer o una línea tiene mal el formato.
     */
    private static List<Transferencia> leerTransferencias(Path fichero) throws IOException {
        List<Transferencia> lista = new ArrayList<>();
        for (String linea : Files.readAllLines(fichero, StandardCharsets.UTF_8)) {
            if (linea.isBlank()) {
                continue; // saltamos líneas vacías
            }
            String[] partes = linea.trim().split(";");
            try {
                lista.add(new Transferencia(partes[0], Double.parseDouble(partes[1])));
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                throw new IOException("Línea con formato incorrecto en el fichero: " + linea);
            }
        }
        return lista;
    }

    /*
     * procesarConHilos: crea el pool de hilos con ExecutorService, lanza un trabajador por hilo
     * y espera a que todos terminen.
     * Recibe: los datos compartidos, la lista donde guardar los trabajadores (para el informe)
     * y el número de hilos.
     * Devuelve: SALIDA_OK, o SALIDA_FALLO_HILO si algún hilo falló.
     */
    private static int procesarConHilos(DatosCompartidos datos, List<HiloProcesador> hilos, int numHilos)
            throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(numHilos);
        List<Future<?>> tareas = new ArrayList<>();

        for (int i = 0; i < numHilos; i++) {
            HiloProcesador trabajador = new HiloProcesador("Hilo " + i, datos);
            hilos.add(trabajador);
            tareas.add(pool.submit(trabajador));
        }
        pool.shutdown(); // no entran más tareas; las que hay siguen

        // get() espera a que cada tarea termine
        int resultado = SALIDA_OK;
        for (Future<?> tarea : tareas) {
            try {
                tarea.get();
            } catch (ExecutionException e) {
                System.err.println("ProcesadorFT: un hilo terminó con un error: " + e.getCause());
                resultado = SALIDA_FALLO_HILO;
            }
        }
        pool.awaitTermination(1, TimeUnit.MINUTES);

        for (HiloProcesador h : hilos) {
            if (h.haFallado()) {
                resultado = SALIDA_FALLO_HILO;
            }
        }
        return resultado;
    }

    /*
     * escribirInforme: imprime el resumen final con los totales y los datos de cada hilo.
     * Recibe: los hilos ya terminados y el saldo que queda en la cuenta.
     */
    private static void escribirInforme(List<HiloProcesador> hilos, double saldoFinal) {
        int totalProcesadas = 0;
        int totalInternas = 0;
        int totalExternas = 0;
        int totalSinSaldo = 0;
        double dineroProcesado = 0;
        double dineroPagado = 0;

        // Sumamos las cuentas de todos los hilos
        for (HiloProcesador h : hilos) {
            totalProcesadas += h.getProcesadas();
            totalInternas += h.getInternas();
            totalExternas += h.getExternas();
            totalSinSaldo += h.getSinSaldo();
            dineroProcesado += h.getDineroProcesado();
            dineroPagado += h.getDineroPagado();
        }

        System.out.println();
        System.out.println("========== INFORME FINAL ==========");
        System.out.println("Transferencias procesadas (total): " + totalProcesadas);
        System.out.printf(Locale.US, "Dinero procesado (suma de todas): %.2f €%n", dineroProcesado);
        System.out.printf(Locale.US, "Dinero pagado (sin contar las que no tenían saldo): %.2f €%n", dineroPagado);
        System.out.println("Transferencias internas: " + totalInternas);
        System.out.println("Transferencias externas: " + totalExternas);
        System.out.println("Transferencias sin saldo: " + totalSinSaldo);

        System.out.println();
        System.out.println("--- Datos de cada hilo ---");
        for (HiloProcesador h : hilos) {
            System.out.println(h.getNombre() + ":");
            System.out.println("   Transferencias procesadas: " + h.getProcesadas());
            System.out.printf(Locale.US, "   Dinero procesado: %.2f €%n", h.getDineroProcesado());
            System.out.printf(Locale.US, "   Dinero pagado: %.2f €%n", h.getDineroPagado());
            System.out.println("   Internas: " + h.getInternas());
            System.out.println("   Externas: " + h.getExternas());
            System.out.println("   Sin saldo: " + h.getSinSaldo());
        }

        System.out.println();
        System.out.printf(Locale.US, "Quedan %.2f € en la cuenta de la empresa.%n", saldoFinal);
        System.out.println("Fin del proceso.");
    }
}
