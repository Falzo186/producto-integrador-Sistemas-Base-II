import java.util.LinkedHashMap;
import java.util.Map;

// ----------------------------------------------------------------------
// TablaSimbolos: todo lo que el programa declara a nivel superior. La
// llena el primer recorrido (RecolectorDeclaraciones) y la consultan los
// demas. Tenerla completa ANTES de revisar los cuerpos es lo que permite
// usar una clase o un metodo declarado mas abajo (y la recursion).
//
// Estructura:
//   clases      -> clases del programa, por nombre.
//   envoltorio  -> clase ficticia que agrupa lo GLOBAL (variables y
//                  metodos fuera de clase). Java no admite elementos
//                  globales, asi que al traducir se vuelven miembros
//                  'static' de una clase generada con este nombre.
//   importados  -> nombre simple de cada 'importar' -> tipo externo.
// ----------------------------------------------------------------------
public class TablaSimbolos {

    // Nombres de las clases que genera el traductor. Estan prohibidos como
    // identificadores del usuario (ver ReglasDeclaracion) para que nunca choquen.
    public static final String NOMBRE_ENVOLTORIO = "ProgramaGlobal";
    public static final String NOMBRE_APOYO = "JavaESRuntime";

    public final Ambito ambitoGlobal = new Ambito(Ambito.Clase.GLOBAL, null);
    public final SimboloClase envoltorio = new SimboloClase(NOMBRE_ENVOLTORIO, 0, 0, ambitoGlobal, true);
    public final Map<String, SimboloClase> clases = new LinkedHashMap<>();
    public final Map<String, Tipo> importados = new LinkedHashMap<>();

    // Busca un tipo por su nombre. Orden (el mismo que usa Java):
    //   1. clase del programa   2. clase importada   3. java.lang (implicito)
    // 'String' se acepta como sinonimo de 'cadena'. Devuelve null si no existe.
    public Tipo tipoPorNombre(String nombre) {
        if (clases.containsKey(nombre)) {
            return Tipo.deClase(nombre);
        }
        if (importados.containsKey(nombre)) {
            return importados.get(nombre);
        }
        if (nombre.equals("String")) {
            return Tipo.CADENA;
        }
        Class<?> deJavaLang = BibliotecaJava.buscarEnJavaLang(nombre);
        return deJavaLang == null ? null : Tipo.externo(nombre, deJavaLang);
    }

    // Convierte el nodo 'tipo' de la gramatica en un Tipo. Si nombra una clase
    // que no existe, reporta el error y devuelve ERROR para no repetirlo despues.
    public Tipo resolverTipo(JavaESParser.TipoContext ctx, ReporteSemantico reporte) {
        JavaESParser.TipoPrimitivoContext primitivo = ctx.tipoPrimitivo();
        if (primitivo != null) {
            if (primitivo.ENTERO_TIPO() != null) return Tipo.ENTERO;
            if (primitivo.DECIMAL_TIPO() != null) return Tipo.DECIMAL;
            if (primitivo.CADENA_TIPO() != null) return Tipo.CADENA;
            if (primitivo.BOOLEANO_TIPO() != null) return Tipo.BOOLEANO;
            if (primitivo.CARACTER_TIPO() != null) return Tipo.CARACTER;
            return Tipo.VACIO;
        }
        String nombre = ctx.IDENTIFICADOR().getText();
        Tipo tipo = tipoPorNombre(nombre);
        if (tipo == null) {
            reporte.error(ctx.IDENTIFICADOR().getSymbol(), "el tipo '" + nombre
                + "' no esta declarado: no es una clase del programa ni una clase importada"
                + ReglasDeclaracion.sugerencia(nombre));
            return Tipo.ERROR;
        }
        return tipo;
    }

    /** La clase del programa a la que corresponde un tipo-clase; null si el tipo no es de una clase del programa. */
    public SimboloClase claseDe(Tipo tipo) {
        return tipo.es(Tipo.Categoria.CLASE) ? clases.get(tipo.nombre) : null;
    }
}
