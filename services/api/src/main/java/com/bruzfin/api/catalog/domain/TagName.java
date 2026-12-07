package com.bruzfin.api.catalog.domain;

import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Nome de tag: minúsculas sem acento, números e hífens ("#Compras do Mês" vira "compras-do-mes").
 * O {@code #} é só da exibição no app.
 */
@ValueObject
public record TagName(String value) {

    public static final int MAX_LENGTH = 30;
    private static final Pattern VALID = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    public TagName {
        if (value == null || value.length() > MAX_LENGTH || !VALID.matcher(value).matches()) {
            throw new CatalogException(Reason.INVALID_TAG_NAME);
        }
    }

    /** Converte o que o usuário digitou; recusa o que sobrar fora do padrão ou passar de 30 caracteres. */
    public static TagName of(String typed) {
        String text = Names.clean(typed);
        while (text.startsWith("#")) {
            text = text.substring(1).strip();
        }
        text = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[\\s_]+", "-")
                .replaceAll("-{2,}", "-");
        return new TagName(text);
    }

    @Override
    public String toString() {
        return "TagName[****]";
    }
}
