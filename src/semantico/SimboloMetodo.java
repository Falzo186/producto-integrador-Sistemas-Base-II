import java.util.ArrayList;
import java.util.List;

// ----------------------------------------------------------------------
// SimboloMetodo: firma completa de un metodo (de clase, global o de la
// biblioteca de Java). La firma = nombre + tipos de los parametros; por
// eso dos metodos con el mismo nombre y distintos parametros (sobrecarga)
// son simbolos distintos y validos.
// ----------------------------------------------------------------------
public class SimboloMetodo extends Simbolo {

    public final Tipo tipoRetorno;
    public final List<Tipo> tiposParametros = new ArrayList<>();

    public SimboloMetodo(String nombre, Tipo tipoRetorno, int linea, int columna) {
        super(nombre, linea, columna);
        this.tipoRetorno = tipoRetorno;
    }

    /** Metodo conocido de la biblioteca de Java (cadena u Object): no tiene declaracion en el programa. */
    public static SimboloMetodo deBiblioteca(String nombre, Tipo tipoRetorno, Tipo... parametros) {
        SimboloMetodo m = new SimboloMetodo(nombre, tipoRetorno, 0, 0);
        for (Tipo p : parametros) {
            m.tiposParametros.add(p);
        }
        return m;
    }

    public boolean mismaFirma(SimboloMetodo otro) {
        return nombre.equals(otro.nombre) && tiposParametros.equals(otro.tiposParametros);
    }

    /** Firma legible para mensajes: sumar(entero, entero). */
    public String firma() {
        StringBuilder sb = new StringBuilder(nombre).append("(");
        for (int i = 0; i < tiposParametros.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(tiposParametros.get(i));
        }
        return sb.append(")").toString();
    }
}
