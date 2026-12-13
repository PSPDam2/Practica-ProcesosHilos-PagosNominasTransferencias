package es.dam.procft;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/*
 * Clase DatosCompartidos
 *
 * Qué hace: es la clase que usan todos los hilos a la vez. Guarda la lista de transferencias,
 * el saldo de la empresa y los 3 ficheros de salida. Los métodos son "synchronized" para que
 * solo entre un hilo cada vez y no se pisen.
 *
 * Constructor recibe:
 *   transferencias -> la lista leída del fichero
 *   saldoInicial   -> el dinero que tiene la empresa al empezar
 *   carpeta        -> dónde se crean los 3 ficheros de salida
 *
 * Salidas: los ficheros transferencias_internas, transferencias_externas y
 * transferencias_sin_saldo.
 */
public class DatosCompartidos {

    // Nombres de los ficheros de salida
    public static final String FICHERO_INTERNAS = "transferencias_internas";
    public static final String FICHERO_EXTERNAS = "transferencias_externas";
    public static final String FICHERO_SIN_SALDO = "transferencias_sin_saldo";

    private final List<Transferencia> transferencias;
    private int siguiente = 0;   // por cuál transferencia vamos
    private double saldo;        // dinero que le queda a la empresa

    private final BufferedWriter escritorInternas;
    private final BufferedWriter escritorExternas;
    private final BufferedWriter escritorSinSaldo;

    /*
     * Constructor: guarda los datos y abre los 3 ficheros (si ya existían, se vacían).
     * Recibe: transferencias, saldoInicial y carpeta.
     * Lanza IOException si no se puede crear algún fichero.
     */
    public DatosCompartidos(List<Transferencia> transferencias, double saldoInicial, Path carpeta) throws IOException {
        this.transferencias = transferencias;
        this.saldo = saldoInicial;
        this.escritorInternas = Files.newBufferedWriter(carpeta.resolve(FICHERO_INTERNAS), StandardCharsets.UTF_8);
        this.escritorExternas = Files.newBufferedWriter(carpeta.resolve(FICHERO_EXTERNAS), StandardCharsets.UTF_8);
        this.escritorSinSaldo = Files.newBufferedWriter(carpeta.resolve(FICHERO_SIN_SALDO), StandardCharsets.UTF_8);
    }

    /*
     * cogerSiguiente: da la siguiente transferencia a un hilo.
     * Es synchronized para que dos hilos no cojan la misma.
     * Devuelve la transferencia, o null si ya no quedan.
     */
    public synchronized Transferencia cogerSiguiente() {
        if (siguiente >= transferencias.size()) {
            return null; // ya no quedan
        }
        Transferencia t = transferencias.get(siguiente);
        siguiente++;
        return t;
    }

    /*
     * pagar: resta el importe del saldo si hay dinero suficiente.
     * Es synchronized para mirar y restar de golpe (si no, dos hilos podrían gastar el mismo dinero).
     * Recibe el importe. Devuelve true si se pagó, false si no había saldo.
     */
    public synchronized boolean pagar(double importe) {
        if (saldo >= importe) {
            saldo = saldo - importe;
            return true;
        }
        return false;
    }

    /* Devuelve el saldo que queda en la cuenta de la empresa. */
    public synchronized double getSaldo() {
        return saldo;
    }

    /* grabarInterna: escribe la transferencia en el fichero de internas. Recibe la transferencia. */
    public synchronized void grabarInterna(Transferencia t) throws IOException {
        escribirLinea(escritorInternas, t);
    }

    /* grabarExterna: escribe la transferencia en el fichero de externas. Recibe la transferencia. */
    public synchronized void grabarExterna(Transferencia t) throws IOException {
        escribirLinea(escritorExternas, t);
    }

    /* grabarSinSaldo: escribe la transferencia en el fichero de sin saldo. Recibe la transferencia. */
    public synchronized void grabarSinSaldo(Transferencia t) throws IOException {
        escribirLinea(escritorSinSaldo, t);
    }

    /* escribirLinea: escribe "cuenta;importe" y salta de línea. Recibe el fichero y la transferencia. */
    private void escribirLinea(BufferedWriter escritor, Transferencia t) throws IOException {
        escritor.write(t.getCuenta() + ";" + String.format(Locale.US, "%.2f", t.getImporte()));
        escritor.newLine();
    }

    /*
     * cerrarFicheros: cierra los 3 ficheros (así se guarda todo lo pendiente).
     * Se llama cuando todos los hilos ya han terminado.
     */
    public synchronized void cerrarFicheros() throws IOException {
        try {
            escritorInternas.close();
        } finally {
            try {
                escritorExternas.close();
            } finally {
                escritorSinSaldo.close();
            }
        }
    }
}
