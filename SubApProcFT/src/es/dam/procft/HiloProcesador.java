package es.dam.procft;

import java.io.IOException;
import java.util.Locale;

/*
 * Clase HiloProcesador
 *
 * Qué hace: es un trabajador. Coge transferencias de la clase compartida hasta que no queden.
 * Para cada una intenta pagarla: si no hay saldo va al fichero de sin saldo; si hay saldo y es
 * interna espera 1 segundo y va al de internas; si es externa va al de externas.
 * Cada hilo lleva sus propias cuentas, por eso no necesita sincronizarlas.
 *
 * Constructor recibe: el nombre del hilo (ej. "Hilo 0") y los datos compartidos.
 * Salidas: va escribiendo por pantalla lo que hace y deja los contadores para el informe.
 */
public class HiloProcesador implements Runnable {

    private static final int RETARDO_INTERNA_MS = 1000; // simula las validaciones del banco

    private final String nombre;
    private final DatosCompartidos datos;

    // Contadores de este hilo
    private int procesadas = 0;
    private double dineroProcesado = 0; // suma de todas, también las sin saldo
    private double dineroPagado = 0;    // suma de las que sí se pagaron
    private int internas = 0;
    private int externas = 0;
    private int sinSaldo = 0;

    private boolean fallo = false; // se pone a true si algo sale mal en el hilo

    /* Constructor: guarda el nombre y los datos compartidos. */
    public HiloProcesador(String nombre, DatosCompartidos datos) {
        this.nombre = nombre;
        this.datos = datos;
    }

    /* run: lo que hace el hilo al arrancar. Coge y procesa transferencias hasta que se acaben. */
    @Override
    public void run() {
        try {
            Transferencia t = datos.cogerSiguiente();
            while (t != null) {
                procesar(t);
                t = datos.cogerSiguiente();
            }
        } catch (IOException e) {
            fallo = true;
            System.err.println(nombre + ": error escribiendo en un fichero de salida: " + e.getMessage());
        } catch (InterruptedException e) {
            fallo = true;
            Thread.currentThread().interrupt();
            System.err.println(nombre + ": me han interrumpido mientras trabajaba.");
        }
    }

    /*
     * procesar: paga, graba y cuenta una transferencia.
     * Recibe: la transferencia.
     * Lanza IOException si falla al grabar e InterruptedException si interrumpen la espera.
     */
    private void procesar(Transferencia t) throws IOException, InterruptedException {
        // Cuenta como procesada aunque no haya saldo
        procesadas++;
        dineroProcesado += t.getImporte();

        boolean hayDinero = datos.pagar(t.getImporte());

        if (!hayDinero) {
            datos.grabarSinSaldo(t);
            sinSaldo++;
            escribirMensaje("Cuenta " + t.getCuenta() + " - NO hay saldo para pagar " + formato(t.getImporte())
                    + " €. Va al fichero de sin saldo.");
            return;
        }

        dineroPagado += t.getImporte();

        if (t.esInterna()) {
            // La espera va fuera de los synchronized para que los demás hilos sigan trabajando
            Thread.sleep(RETARDO_INTERNA_MS);
            datos.grabarInterna(t);
            internas++;
            escribirMensaje("Cuenta " + t.getCuenta() + " - Actualizamos el saldo con el importe "
                    + formato(t.getImporte()) + " €. Grabamos transferencia interna.");
        } else {
            datos.grabarExterna(t);
            externas++;
            escribirMensaje("Cuenta " + t.getCuenta() + " - Actualizamos el saldo con el importe "
                    + formato(t.getImporte()) + " €. Grabamos transferencia externa.");
        }
    }

    /* escribirMensaje: imprime un texto con el nombre del hilo delante. */
    private void escribirMensaje(String texto) {
        System.out.println("[" + nombre + "] " + texto);
    }

    /* formato: pasa un número a texto con 2 decimales y punto (ej. "2755.23"). */
    private static String formato(double numero) {
        return String.format(Locale.US, "%.2f", numero);
    }

    /* Devuelve el nombre del hilo. */
    public String getNombre() { return nombre; }

    /* Devuelve cuántas transferencias ha procesado este hilo. */
    public int getProcesadas() { return procesadas; }

    /* Devuelve el dinero procesado (con y sin saldo). */
    public double getDineroProcesado() { return dineroProcesado; }

    /* Devuelve el dinero que sí se pagó. */
    public double getDineroPagado() { return dineroPagado; }

    /* Devuelve cuántas internas procesó. */
    public int getInternas() { return internas; }

    /* Devuelve cuántas externas procesó. */
    public int getExternas() { return externas; }

    /* Devuelve cuántas transferencias sin saldo procesó. */
    public int getSinSaldo() { return sinSaldo; }

    /* Devuelve true si el hilo terminó con un error. */
    public boolean haFallado() { return fallo; }
}
