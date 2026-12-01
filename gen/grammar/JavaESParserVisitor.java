// Generated from grammar/JavaESParser.g4 by ANTLR 4.13.2
import org.antlr.v4.runtime.tree.ParseTreeVisitor;

/**
 * This interface defines a complete generic visitor for a parse tree produced
 * by {@link JavaESParser}.
 *
 * @param <T> The return type of the visit operation. Use {@link Void} for
 * operations with no return type.
 */
public interface JavaESParserVisitor<T> extends ParseTreeVisitor<T> {
	/**
	 * Visit a parse tree produced by {@link JavaESParser#programa}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitPrograma(JavaESParser.ProgramaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#elementoGlobal}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitElementoGlobal(JavaESParser.ElementoGlobalContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#paqueteDecl}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitPaqueteDecl(JavaESParser.PaqueteDeclContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#importacionDecl}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitImportacionDecl(JavaESParser.ImportacionDeclContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#rutaCalificada}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitRutaCalificada(JavaESParser.RutaCalificadaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#claseDecl}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitClaseDecl(JavaESParser.ClaseDeclContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#miembroClase}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitMiembroClase(JavaESParser.MiembroClaseContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#declaracionGlobal}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitDeclaracionGlobal(JavaESParser.DeclaracionGlobalContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#declaracionVariable}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitDeclaracionVariable(JavaESParser.DeclaracionVariableContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#variablesDeclaradas}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitVariablesDeclaradas(JavaESParser.VariablesDeclaradasContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#variableDeclarada}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitVariableDeclarada(JavaESParser.VariableDeclaradaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#metodoDecl}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitMetodoDecl(JavaESParser.MetodoDeclContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#modificadores}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitModificadores(JavaESParser.ModificadoresContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#modificador}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitModificador(JavaESParser.ModificadorContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#parametros}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitParametros(JavaESParser.ParametrosContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#parametro}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitParametro(JavaESParser.ParametroContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#tipo}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitTipo(JavaESParser.TipoContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#tipoPrimitivo}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitTipoPrimitivo(JavaESParser.TipoPrimitivoContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#bloque}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitBloque(JavaESParser.BloqueContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion(JavaESParser.InstruccionContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#varLocalDecl}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitVarLocalDecl(JavaESParser.VarLocalDeclContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_if}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_if(JavaESParser.Instruccion_ifContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_while}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_while(JavaESParser.Instruccion_whileContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_for}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_for(JavaESParser.Instruccion_forContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#forInicializacion}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitForInicializacion(JavaESParser.ForInicializacionContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#declaracionFor}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitDeclaracionFor(JavaESParser.DeclaracionForContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#listaExpresiones}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitListaExpresiones(JavaESParser.ListaExpresionesContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_doWhile}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_doWhile(JavaESParser.Instruccion_doWhileContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_switch}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_switch(JavaESParser.Instruccion_switchContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#casoSwitch}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitCasoSwitch(JavaESParser.CasoSwitchContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#defectoSwitch}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitDefectoSwitch(JavaESParser.DefectoSwitchContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_tryCatch}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_tryCatch(JavaESParser.Instruccion_tryCatchContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#capturarSecuencias}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitCapturarSecuencias(JavaESParser.CapturarSecuenciasContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#capturarSecuencia}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitCapturarSecuencia(JavaESParser.CapturarSecuenciaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#finalmenteSecuencia}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitFinalmenteSecuencia(JavaESParser.FinalmenteSecuenciaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_return}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_return(JavaESParser.Instruccion_returnContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_break}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_break(JavaESParser.Instruccion_breakContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_continue}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_continue(JavaESParser.Instruccion_continueContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#instruccion_simple}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInstruccion_simple(JavaESParser.Instruccion_simpleContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#expresion}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitExpresion(JavaESParser.ExpresionContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#asignacion}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitAsignacion(JavaESParser.AsignacionContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#operadorAsignacion}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitOperadorAsignacion(JavaESParser.OperadorAsignacionContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#logicoOr}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitLogicoOr(JavaESParser.LogicoOrContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#logicoAnd}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitLogicoAnd(JavaESParser.LogicoAndContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#igualdad}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitIgualdad(JavaESParser.IgualdadContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#relacion}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitRelacion(JavaESParser.RelacionContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#suma}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitSuma(JavaESParser.SumaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#producto}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitProducto(JavaESParser.ProductoContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#unaria}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitUnaria(JavaESParser.UnariaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#postfijo}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitPostfijo(JavaESParser.PostfijoContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#sufijo}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitSufijo(JavaESParser.SufijoContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#primaria}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitPrimaria(JavaESParser.PrimariaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#literal}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitLiteral(JavaESParser.LiteralContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#invocable}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitInvocable(JavaESParser.InvocableContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#nuevaInstancia}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitNuevaInstancia(JavaESParser.NuevaInstanciaContext ctx);
	/**
	 * Visit a parse tree produced by {@link JavaESParser#argumentos}.
	 * @param ctx the parse tree
	 * @return the visitor result
	 */
	T visitArgumentos(JavaESParser.ArgumentosContext ctx);
}