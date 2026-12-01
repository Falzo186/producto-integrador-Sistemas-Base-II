public class Cuenta {
    private String titular;
    private double saldo;
    static int total = 0;

    public void abrir(String titular, double saldo) {
        this.titular = titular;
        this.saldo = saldo;
        total++;
    }

    public void abrir(String titular) {
        abrir(titular, 0.0);
    }

    public void depositar(double monto) {
        if (monto > 0) {
            saldo += monto;
        }
    }

    public boolean retirar(double monto) {
        if (monto > saldo) {
            return false;
        }
        saldo -= monto;
        return true;
    }

    public String toString() {
        return "Cuenta de " + titular + ": " + saldo;
    }
}
