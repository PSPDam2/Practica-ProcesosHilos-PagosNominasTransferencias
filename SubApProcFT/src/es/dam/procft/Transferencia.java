package es.dam.procft;

/*
 * Clase Transferencia
 *
 * Qué hace: guarda una línea del fichero de transferencias (cuenta e importe).
 * Constructor recibe: la cuenta (String de 9 dígitos) y el importe.
 * Salidas: ninguna, solo se consulta con los métodos get.
 */
public class Transferencia {

    private final String cuenta;
    private final double importe;

    /* Constructor: guarda la cuenta y el importe. */
    public Transferencia(String cuenta, double importe) {
        this.cuenta = cuenta;
        this.importe = importe;
    }

    /* Devuelve la cuenta. */
    public String getCuenta() {
        return cuenta;
    }

    /* Devuelve el importe. */
    public double getImporte() {
        return importe;
    }

    /* Devuelve true si la cuenta empieza por 1 (interna); si no, es externa. */
    public boolean esInterna() {
        return cuenta.startsWith("1");
    }
}
