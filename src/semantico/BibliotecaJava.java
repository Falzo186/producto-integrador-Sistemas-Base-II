import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

// ----------------------------------------------------------------------
// BibliotecaJava: lo que el analizador sabe de la biblioteca estandar de
// Java (lo que NO esta escrito en el programa JavaES).
//
// 1) Existencia y jerarquia de clases: en vez de mantener a mano una
//    lista de clases y excepciones (siempre quedaria incompleta), se le
//    PREGUNTA al propio JDK por reflexion: "existe java.lang.Exception?,
//    es subclase de Throwable?". La clase solo se localiza, nunca se
//    ejecuta su codigo (initialize = false).
// 2) Metodos de 'cadena' (String) y de Object: tabla explicita con su
//    firma y tipo de retorno, para poder verificar tipos en llamadas
//    como nombre.length() o texto.charAt(0).
// ----------------------------------------------------------------------
public final class BibliotecaJava {

    private BibliotecaJava() { }

    // ---- Clases ----------------------------------------------------------

    // Busca una clase por su nombre calificado ("java.util.Random"). Tambien
    // prueba clases anidadas ("java.util.Map.Entry" es Map$Entry por dentro).
    public static Class<?> buscarClase(String nombreCalificado) {
        String nombre = nombreCalificado;
        while (true) {
            try {
                return Class.forName(nombre, false, BibliotecaJava.class.getClassLoader());
            } catch (ClassNotFoundException | LinkageError e) {
                int punto = nombre.lastIndexOf('.');
                if (punto < 0) {
                    return null;
                }
                nombre = nombre.substring(0, punto) + "$" + nombre.substring(punto + 1);
            }
        }
    }

    /** Java importa java.lang.* de forma implicita: Exception, Math, Integer, Object... */
    public static Class<?> buscarEnJavaLang(String nombreSimple) {
        Class<?> c = buscarClase("java.lang." + nombreSimple);
        // Class.forName en Windows no distingue mayusculas al leer de disco en
        // algunos casos; exigimos que el nombre coincida exactamente.
        return (c != null && c.getSimpleName().equals(nombreSimple) && Modifier.isPublic(c.getModifiers())) ? c : null;
    }

    public static boolean esExcepcion(Class<?> c) {
        return Throwable.class.isAssignableFrom(c);
    }

    // Excepcion "verificada" (checked): Java obliga a que el bloque 'intentar'
    // pueda lanzarla para poder capturarla. Las de RuntimeException y Error no.
    public static boolean esVerificada(Class<?> c) {
        return esExcepcion(c) && !RuntimeException.class.isAssignableFrom(c) && !Error.class.isAssignableFrom(c);
    }

    // ---- Metodos de Object (los tiene cualquier objeto) --------------------

    public static List<SimboloMetodo> metodosDeObject(String nombre) {
        List<SimboloMetodo> lista = new ArrayList<>();
        switch (nombre) {
            case "toString": lista.add(SimboloMetodo.deBiblioteca(nombre, Tipo.CADENA)); break;
            case "hashCode": lista.add(SimboloMetodo.deBiblioteca(nombre, Tipo.ENTERO)); break;
            // El parametro es Object: acepta cualquier valor, por eso DESCONOCIDO.
            case "equals": lista.add(SimboloMetodo.deBiblioteca(nombre, Tipo.BOOLEANO, Tipo.DESCONOCIDO)); break;
            case "getClass": lista.add(SimboloMetodo.deBiblioteca(nombre, Tipo.DESCONOCIDO)); break;
            default: break;
        }
        return lista;
    }

    // ---- Metodos de cadena (String) ----------------------------------------

    public static List<SimboloMetodo> metodosDeCadena(String nombre) {
        List<SimboloMetodo> l = new ArrayList<>();
        Tipo E = Tipo.ENTERO, C = Tipo.CADENA, B = Tipo.BOOLEANO, K = Tipo.CARACTER, X = Tipo.DESCONOCIDO;
        switch (nombre) {
            case "length": l.add(m(nombre, E)); break;
            case "charAt": l.add(m(nombre, K, E)); break;
            case "substring": l.add(m(nombre, C, E)); l.add(m(nombre, C, E, E)); break;
            // indexOf(int) de Java recibe el codigo del caracter: por eso ENTERO (caracter se ensancha).
            case "indexOf":
            case "lastIndexOf":
                l.add(m(nombre, E, C)); l.add(m(nombre, E, E)); l.add(m(nombre, E, C, E)); l.add(m(nombre, E, E, E)); break;
            case "equals": l.add(m(nombre, B, X)); break;
            case "equalsIgnoreCase": l.add(m(nombre, B, C)); break;
            case "isEmpty":
            case "isBlank": l.add(m(nombre, B)); break;
            case "toUpperCase":
            case "toLowerCase":
            case "trim":
            case "strip":
            case "toString": l.add(m(nombre, C)); break;
            case "contains":
            case "startsWith":
            case "endsWith": l.add(m(nombre, B, C)); break;
            case "compareTo":
            case "compareToIgnoreCase": l.add(m(nombre, E, C)); break;
            case "replace": l.add(m(nombre, C, C, C)); l.add(m(nombre, C, K, K)); break;
            case "concat": l.add(m(nombre, C, C)); break;
            case "repeat": l.add(m(nombre, C, E)); break;
            case "hashCode": l.add(m(nombre, E)); break;
            default: break;
        }
        return l;
    }

    private static SimboloMetodo m(String nombre, Tipo retorno, Tipo... parametros) {
        return SimboloMetodo.deBiblioteca(nombre, retorno, parametros);
    }

    // Red de seguridad contra falsos positivos: String tiene muchos mas
    // metodos de los que caben en la tabla. Antes de decir "ese metodo no
    // existe" se confirma con el JDK que de verdad no existe un metodo
    // publico de instancia con ese nombre y esa cantidad de argumentos.
    public static boolean existeEnString(String nombre, int cantidadArgumentos) {
        for (Method metodo : String.class.getMethods()) {
            if (metodo.getName().equals(nombre) && !Modifier.isStatic(metodo.getModifiers())
                    && (metodo.getParameterCount() == cantidadArgumentos || metodo.isVarArgs())) {
                return true;
            }
        }
        return false;
    }
}
