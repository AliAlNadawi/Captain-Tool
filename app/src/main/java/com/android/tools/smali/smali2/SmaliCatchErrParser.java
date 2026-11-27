
 
package com.android.tools.smali.smali2;


import org.antlr.runtime.CommonTokenStream;
import org.antlr.runtime.RecognitionException;
import com.android.tools.smali.smali.smaliParser;

import java.util.ArrayList;
import java.util.List;

/**
 * A sub class of smaliParser that catches errors
 * and provides methods to retrieve them.
 *
 * Doesn't start with an uppercase letter to conform with smaliParser's name.
 */
 /*
Original Author @MikeAndrson (https://github.com/MikeAndrson)
*/
public class SmaliCatchErrParser extends smaliParser {

    private StringBuilder errors = new StringBuilder();
    private List<SyntaxError> syntaxErrors = new ArrayList<>();

    public SmaliCatchErrParser(CommonTokenStream tokens) {
        super(tokens);
    }

    @Override
    public void emitErrorMessage(String msg) {
        errors.append(msg).append("\n");
    }

    public String getErrorsString() {
        return errors.toString();
    }

    @Override
    public void displayRecognitionError(String[] tokenNames, RecognitionException e) {
        syntaxErrors.add(new SyntaxError(
                e.line,
                e.charPositionInLine,
                e.line,
                e.charPositionInLine + (e.token != null ? e.token.getText().length() : 1),
                getErrorMessage(e, tokenNames)
        ));

        super.displayRecognitionError(tokenNames, e);
    }

    public List<SyntaxError> getErrors() {
        return syntaxErrors;
    }
}
