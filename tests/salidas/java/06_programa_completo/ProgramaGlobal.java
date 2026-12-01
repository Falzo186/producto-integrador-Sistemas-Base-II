public class ProgramaGlobal {
    static int aprobados = 0;
    final static double MINIMO = 70.0;

    static double promediar(double a, double b) {
        return (a + b) / 2;
    }

    static String evaluar(double nota) {
        if (nota >= MINIMO) {
            aprobados++;
            if (nota >= 90) {
                return "Excelente";
            }
            return "Aprobado";
        } else {
            return "Reprobado";
        }
    }

    static void principal() {
        double suma = 0;
        int alumnos = 3;
        for (int i = 1; i <= alumnos; i++) {
            double nota = 0;
            switch (i) {
                case 1: {
                    nota = promediar(100, 90);
                    break;
                }
                case 2: {
                    nota = promediar(80, 77);
                    break;
                }
                default: {
                    nota = promediar(50, 54);
                }
            }
            suma += nota;
            System.out.println("Alumno " + i + ": " + nota + " " + evaluar(nota));
        }
        System.out.println("Aprobados: " + aprobados + " de " + alumnos);
        System.out.println("Promedio del grupo: " + suma / alumnos);
    }

    public static void main(String[] args) {
        principal();
    }
}
