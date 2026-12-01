import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import java.util.List;

// ----------------------------------------------------------------------
// UtilArbol: preguntas sobre la FORMA de una expresion en el arbol.
//
// La gramatica codifica la precedencia con una regla por nivel
// (expresion -> asignacion -> logicoOr -> ... -> unaria -> postfijo).
// Por eso hasta la expresion mas simple, "x", es una cadena de ~10 nodos
// con un solo hijo cada uno. Estas utilidades bajan por esa cadena para
// responder preguntas como "esta expresion es solo un nombre?".
// ----------------------------------------------------------------------
public final class UtilArbol {

    private UtilArbol() { }

    // Si la expresion es "solo un postfijo" (sin operadores binarios, de
    // asignacion ni prefijos), devuelve ese postfijo; si no, null.
    // Con atravesarParentesis tambien mira dentro de "(...)": en Java
    // "(x)" sigue siendo la variable x, asi que "(x) = 5" es valido.
    public static JavaESParser.PostfijoContext postfijoDirecto(ParseTree expresion, boolean atravesarParentesis) {
        ParseTree nodo = expresion;
        while (nodo != null) {
            if (nodo instanceof JavaESParser.PostfijoContext) {
                JavaESParser.PostfijoContext p = (JavaESParser.PostfijoContext) nodo;
                if (atravesarParentesis && p.sufijo().isEmpty() && p.primaria().expresion() != null) {
                    nodo = p.primaria().expresion();
                    continue;
                }
                return p;
            }
            // Un nodo intermedio con mas de un hijo tiene un operador: ya no es "directo".
            if (!(nodo instanceof ParserRuleContext) || nodo.getChildCount() != 1) {
                return null;
            }
            nodo = nodo.getChild(0);
        }
        return null;
    }

    /** Si la expresion es exactamente un nombre simple (con parentesis opcionales), devuelve su nodo; si no, null. */
    public static JavaESParser.InvocableContext nombreDirecto(ParseTree expresion) {
        JavaESParser.PostfijoContext p = postfijoDirecto(expresion, true);
        if (p == null || !p.sufijo().isEmpty() || p.primaria().invocable() == null) {
            return null;
        }
        JavaESParser.InvocableContext inv = p.primaria().invocable();
        return inv.IDENTIFICADOR() != null ? inv : null;
    }

    // Java solo admite como INSTRUCCION ciertas expresiones: asignacion,
    // ++/--, llamada a metodo y creacion de objeto. "5 + 3;" o "x;" no son
    // instrucciones (javac: "not a statement"). La gramatica de JavaES las
    // deja pasar, asi que se revisa aqui mirando solo la forma.
    public static boolean esInstruccionValida(JavaESParser.ExpresionContext expresion) {
        JavaESParser.AsignacionContext asignacion = expresion.asignacion();
        if (asignacion.operadorAsignacion() != null) {
            return true;
        }
        ParseTree nodo = asignacion.logicoOr();
        while (!(nodo instanceof JavaESParser.UnariaContext)) {
            if (nodo.getChildCount() != 1) {
                return false; // hay un operador binario en el nivel superior
            }
            nodo = nodo.getChild(0);
        }
        JavaESParser.UnariaContext unaria = (JavaESParser.UnariaContext) nodo;
        if (unaria.getChildCount() > 1) {
            // Con prefijos solo vale si el mas externo es ++ o --.
            int tipo = ((TerminalNode) unaria.getChild(0)).getSymbol().getType();
            return tipo == JavaESParser.INCREMENTO || tipo == JavaESParser.DECREMENTO;
        }
        JavaESParser.PostfijoContext postfijo = unaria.postfijo();
        List<JavaESParser.SufijoContext> sufijos = postfijo.sufijo();
        if (sufijos.isEmpty()) {
            return postfijo.primaria().nuevaInstancia() != null;
        }
        JavaESParser.SufijoContext ultimo = sufijos.get(sufijos.size() - 1);
        return ultimo.argumentos() != null || ultimo.INCREMENTO() != null || ultimo.DECREMENTO() != null;
    }

    // En "para (inicio; condicion; actualizacion)" tanto la condicion como la
    // actualizacion son opcionales y ambas son 'expresion', asi que ANTLR las
    // entrega en una sola lista. Se distinguen por su posicion respecto al
    // segundo punto y coma: antes = condicion, despues = actualizacion.
    public static JavaESParser.ExpresionContext condicionDelPara(JavaESParser.Instruccion_forContext ctx) {
        int segundoPuntoYComa = ctx.PUNTO_Y_COMA(1).getSymbol().getTokenIndex();
        for (JavaESParser.ExpresionContext e : ctx.expresion()) {
            if (e.getStart().getTokenIndex() < segundoPuntoYComa) {
                return e;
            }
        }
        return null;
    }

    public static JavaESParser.ExpresionContext actualizacionDelPara(JavaESParser.Instruccion_forContext ctx) {
        int segundoPuntoYComa = ctx.PUNTO_Y_COMA(1).getSymbol().getTokenIndex();
        for (JavaESParser.ExpresionContext e : ctx.expresion()) {
            if (e.getStart().getTokenIndex() > segundoPuntoYComa) {
                return e;
            }
        }
        return null;
    }

    /** Token del hijo i-esimo cuando es un terminal (operadores en cadenas "a + b - c"). */
    public static Token tokenHijo(ParserRuleContext ctx, int i) {
        return ((TerminalNode) ctx.getChild(i)).getSymbol();
    }
}
