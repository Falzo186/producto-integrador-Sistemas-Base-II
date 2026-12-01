import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// ----------------------------------------------------------------------
// SimboloClase: una clase del programa con sus miembros.
//
// Los atributos viven en un Ambito (para que la busqueda de nombres suba
// de bloque -> metodo -> clase -> global con el mismo mecanismo). Los
// metodos van en una tabla aparte porque admiten sobrecarga: un nombre
// puede tener varias firmas.
//
// La clase "envoltorio" es especial: no la escribe el usuario; agrupa las
// variables y metodos GLOBALES, que Java no permite fuera de una clase.
// ----------------------------------------------------------------------
public class SimboloClase extends Simbolo {

    public final Ambito atributos;
    public final Map<String, List<SimboloMetodo>> metodos = new LinkedHashMap<>();
    public final boolean esEnvoltorio;

    public SimboloClase(String nombre, int linea, int columna, Ambito atributos, boolean esEnvoltorio) {
        super(nombre, linea, columna);
        this.atributos = atributos;
        this.esEnvoltorio = esEnvoltorio;
    }

    public void agregarMetodo(SimboloMetodo metodo) {
        metodo.propietaria = this;
        metodos.computeIfAbsent(metodo.nombre, k -> new ArrayList<>()).add(metodo);
    }

    /** Todas las sobrecargas con ese nombre (lista vacia si no hay ninguna). */
    public List<SimboloMetodo> metodosLlamados(String nombre) {
        List<SimboloMetodo> lista = metodos.get(nombre);
        return lista == null ? new ArrayList<>() : lista;
    }
}
