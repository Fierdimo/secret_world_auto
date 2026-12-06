package com.secretworld.auto.feature.voice;

// El modelo de lenguaje del proceso :llm, visto desde la app. Ver LanguageModelService.
interface ILanguageModel {
    // 0 cargando, 1 listo, 2 falló.
    int state();

    // Deja el prefijo procesado. Bloquea mientras tanto.
    void warm(String prefix);

    // stopAt: un carácter más en el que cortar, o "" para ninguno.
    String complete(String prefix, String request, boolean singleLine, String stopAt);

    // Corta la generación en curso: quien la pidió ya no espera. No bloquea.
    oneway void cancel();
}
