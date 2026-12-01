public class ProgramaGlobal {
    static void principal() {
        Cuenta ana = new Cuenta();
        ana.abrir("Ana", 1000);
        ana.depositar(500);
        System.out.println(ana);
        if (!ana.retirar(5000)) {
            System.out.println("Retiro rechazado");
        }
        ana.retirar(200);
        System.out.println(ana);
        Cuenta luis = new Cuenta();
        luis.abrir("Luis");
        luis.depositar(50);
        System.out.println(luis);
        System.out.println("Cuentas creadas: " + Cuenta.total);
    }

    public static void main(String[] args) {
        principal();
    }
}
