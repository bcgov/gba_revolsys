package com.revolsys.record.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the column references in a style's SQL filter query, and rewrites them.
 * <p>
 * A style's <code>sqlFilter</code>/<code>queryFilter</code> holds a raw SQL fragment. To
 * apply a style to a layer with different field names those column references have to be
 * renamed, and to report compatibility they have to be listed. Both need the same thing:
 * knowing which words in the query are columns and which are not.
 * <p>
 * The discrimination is purely structural: literals, comments, template variables,
 * numbers, function names and reserved words are skipped, and everything else is emitted as
 * a candidate. Nothing is checked against a list of the source layer's fields, so a style
 * can be analysed on its own. A word that survives but is not really a column costs only an
 * extra row in the field-mapping dialog, which the caller leaves unmapped; the opposite
 * error -- deciding a real column is not one -- would silently drop it from remapping and
 * leave a filter matching no records, so the rules below only ever exclude words that
 * cannot legally be an unquoted column name.
 * <p>
 * This is a scanner rather than a use of
 * {@link QueryValue#parseWhere} because there is no way back:
 * re-serializing a parsed condition needs a <code>RecordStore</code>, so a
 * parse/mutate/re-emit round trip would silently rewrite the user's query text. Scanning
 * also works on a style file that has never been attached to a layer, where no
 * <code>RecordDefinition</code> is available.
 */
public final class SqlIdentifierScanner {

  /**
   * A column reference in the query: a path of one or more '.'-separated segments, each
   * either a plain identifier or a double-quoted one.
   */
  public static final class Token {
    private final int startIndex;

    private final int endIndex;

    private final int firstSegmentEndIndex;

    private final String text;

    private final String firstSegment;

    Token(final String sql, final int startIndex, final int firstSegmentEndIndex,
      final int endIndex) {
      this.startIndex = startIndex;
      this.firstSegmentEndIndex = firstSegmentEndIndex;
      this.endIndex = endIndex;
      this.text = sql.substring(startIndex, endIndex);
      this.firstSegment = unquote(sql.substring(startIndex, firstSegmentEndIndex));
    }

    public int getEndIndex() {
      return this.endIndex;
    }

    /**
     * The field name: the first segment, with any quotes removed. Only this has to exist on
     * the layer -- the rest is navigation through a foreign key or code table.
     */
    public String getFirstSegment() {
      return this.firstSegment;
    }

    /** The end of the first segment, as written (including any closing quote). */
    public int getFirstSegmentEndIndex() {
      return this.firstSegmentEndIndex;
    }

    /** The text after the first segment's '.', as written, or null when there is none. */
    public String getRemainder() {
      final int remainderStart = this.firstSegmentEndIndex - this.startIndex + 1;
      return remainderStart > this.text.length() ? null : this.text.substring(remainderStart);
    }

    public int getStartIndex() {
      return this.startIndex;
    }

    /** The whole reference exactly as written in the query, quotes included. */
    public String getText() {
      return this.text;
    }

    @Override
    public String toString() {
      return this.text;
    }
  }

  /**
   * Words that can never be an unquoted column name. Deliberately excludes words that
   * plausibly could be a column name -- DATE, TIME, YEAR, NUMBER, TEXT, USER and the
   * like -- because excluding a real column is the damaging direction (see the class
   * comment). Type names in a CAST are handled by the AS rule in {@link #tokens} instead of
   * by listing every SQL type here.
   */
  private static final Set<String> KEYWORDS = new HashSet<>(
    Arrays.asList("AND", "OR", "NOT", "NULL", "IS", "IN", "LIKE", "ILIKE", "BETWEEN", "TRUE",
      "FALSE", "CASE", "WHEN", "THEN", "ELSE", "END", "NULLS", "ASC", "DESC", "CAST", "AS",
      "DISTINCT", "EXISTS", "ANY", "ALL", "SOME", "SELECT", "FROM", "WHERE", "GROUP", "HAVING",
      "ORDER", "BY", "JOIN", "INNER", "OUTER", "LEFT", "RIGHT", "FULL", "CROSS", "ON", "UNION",
      "INTERSECT", "MINUS", "EXCEPT", "ESCAPE", "COLLATE", "UNKNOWN", "CURRENT_DATE",
      "CURRENT_TIME", "CURRENT_TIMESTAMP", "CURRENT_USER", "LOCALTIME", "LOCALTIMESTAMP",
      "SYSDATE", "SYSTIMESTAMP"));

  /**
   * Words a new column name is quoted for when written into a query. Unlike
   * {@link #KEYWORDS} this errs towards inclusion: quoting a name that did not need it is
   * harmless, whereas an unquoted reserved word makes the query unparseable.
   */
  private static final Set<String> RESERVED_WORDS = new HashSet<>(KEYWORDS);
  static {
    RESERVED_WORDS.addAll(Arrays.asList("ALTER", "ARRAY", "CHECK", "COLUMN", "CONSTRAINT",
      "CREATE", "DEFAULT", "DELETE", "DROP", "ELSIF", "FETCH", "FOR", "FOREIGN", "GRANT",
      "IF", "INSERT", "INTERVAL", "INTO", "KEY", "LATERAL", "LIMIT", "NATURAL", "OF", "OFFSET",
      "ONLY", "OVER", "PARTITION", "PRIMARY", "REFERENCES", "RETURNING", "REVOKE", "ROW",
      "ROWS", "SET", "TABLE", "TO", "TOP", "UNIQUE", "UPDATE", "USING", "VALUES", "WINDOW",
      "WITH"));
  }

  /** The index just past the quoted identifier starting at <code>i</code> (a '"'). */
  private static int endOfQuoted(final String sql, int i) {
    final int length = sql.length();
    i++;
    while (i < length) {
      if (sql.charAt(i) == '"') {
        if (i + 1 < length && sql.charAt(i + 1) == '"') {
          i += 2; // escaped quote
        } else {
          return i + 1;
        }
      } else {
        i++;
      }
    }
    return length;
  }

  /** The index just past the path segment (plain or quoted) starting at <code>i</code>. */
  private static int endOfSegment(final String sql, int i) {
    if (sql.charAt(i) == '"') {
      return endOfQuoted(sql, i);
    }
    final int length = sql.length();
    while (i < length && isIdentifierPart(sql.charAt(i))) {
      i++;
    }
    return i;
  }

  /** The index just past the [...] index expression starting at <code>i</code> (a '['). */
  private static int endOfIndex(final String sql, int i) {
    final int length = sql.length();
    int depth = 0;
    while (i < length) {
      final char c = sql.charAt(i);
      if (c == '\'' || c == '"') {
        // Skip a literal so a ']' inside it does not end the index.
        i++;
        while (i < length && sql.charAt(i) != c) {
          i++;
        }
        i++;
      } else {
        i++;
        if (c == '[') {
          depth++;
        } else if (c == ']') {
          depth--;
          if (depth == 0) {
            return i;
          }
        }
      }
    }
    return length;
  }

  private static boolean isIdentifierPart(final char c) {
    return Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '#';
  }

  private static boolean isIdentifierStart(final char c) {
    return Character.isLetter(c) || c == '_';
  }

  /** True when the word beginning at <code>start</code> is preceded by the keyword AS. */
  private static boolean isAfterAs(final String sql, final int start) {
    int i = start - 1;
    while (i >= 0 && Character.isWhitespace(sql.charAt(i))) {
      i--;
    }
    final int end = i + 1;
    while (i >= 0 && isIdentifierPart(sql.charAt(i))) {
      i--;
    }
    final int wordStart = i + 1;
    return end - wordStart == 2 && "AS".equalsIgnoreCase(sql.substring(wordStart, end));
  }

  /**
   * Rewrites the column references named in <code>renames</code> (old name to new name,
   * matched case-insensitively on the unquoted first segment). A new name that is a reserved
   * word or not a plain identifier is written quoted. Everything the scanner did not emit
   * as a token -- whitespace, string literals, comments, template variables, functions,
   * keywords -- is copied through byte for byte.
   * <p>
   * <code>renames</code> is the whole whitelist: a token nobody asked to rename is left
   * alone, so a word the scanner emitted that was not really a column cannot be corrupted.
   */
  public static String rewrite(final String sql, final Map<String, String> renames) {
    if (sql == null || renames == null || renames.isEmpty()) {
      return sql;
    }
    final List<Token> tokens = tokens(sql);
    final StringBuilder result = new StringBuilder(sql.length());
    int copiedTo = 0;
    for (final Token token : tokens) {
      final String newName = valueIgnoreCase(renames, token.getFirstSegment());
      if (newName == null) {
        continue;
      }
      // Replace only the first segment; any remainder is copied through as written.
      result.append(sql, copiedTo, token.getStartIndex());
      result.append(quoteIfNeeded(newName));
      copiedTo = token.getFirstSegmentEndIndex();
    }
    result.append(sql, copiedTo, sql.length());
    return result.toString();
  }

  /**
   * The name as it must be written in a query: quoted when it is a reserved word or holds
   * characters an unquoted identifier cannot.
   */
  static String quoteIfNeeded(final String name) {
    if (name.isEmpty()) {
      return name;
    }
    boolean quote = !isIdentifierStart(name.charAt(0))
      || RESERVED_WORDS.contains(name.toUpperCase());
    for (int i = 1; !quote && i < name.length(); i++) {
      quote = !isIdentifierPart(name.charAt(i));
    }
    return quote ? '"' + name.replace("\"", "\"\"") + '"' : name;
  }

  private static int skipWhitespace(final String sql, int i) {
    while (i < sql.length() && Character.isWhitespace(sql.charAt(i))) {
      i++;
    }
    return i;
  }

  /** The identifier without its surrounding double quotes, with "" unescaped. */
  private static String unquote(final String identifier) {
    if (identifier.isEmpty() || identifier.charAt(0) != '"') {
      return identifier;
    }
    final int end = identifier.length() > 1 && identifier.endsWith("\"")
      ? identifier.length() - 1
      : identifier.length();
    return identifier.substring(1, end).replace("\"\"", "\"");
  }

  /**
   * The words in the query that may be column references. String literals, numbers,
   * comments, <code>{...}</code> template variables, SpEL <code>#variables[...]</code>,
   * function names, unquoted SQL keywords and the word after an <code>AS</code> are all
   * skipped. For <code>PATH.method(...)</code> the path is the reference and the method is
   * dropped.
   */
  public static List<Token> tokens(final String sql) {
    final List<Token> tokens = new ArrayList<>();
    if (sql == null) {
      return tokens;
    }
    final int length = sql.length();
    int i = 0;
    while (i < length) {
      final char c = sql.charAt(i);

      if (c == '\'') {
        // String literal. Without this, NAME = 'TRUCK_ROUTE_IND' would look like two
        // column references instead of one.
        i++;
        while (i < length) {
          if (sql.charAt(i) == '\'') {
            if (i + 1 < length && sql.charAt(i + 1) == '\'') {
              i += 2; // escaped quote
            } else {
              i++;
              break;
            }
          } else {
            i++;
          }
        }

      } else if (c == '{') {
        // RecordDefinitionSqlFilter expands these as UriTemplate variables, e.g.
        // '{username}'. They are not columns.
        while (i < length && sql.charAt(i) != '}') {
          i++;
        }
        if (i < length) {
          i++;
        }

      } else if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
        while (i < length && sql.charAt(i) != '\n') {
          i++;
        }

      } else if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
        i += 2;
        while (i + 1 < length && !(sql.charAt(i) == '*' && sql.charAt(i + 1) == '/')) {
          i++;
        }
        i = Math.min(i + 2, length);

      } else if (c == '#') {
        // A SpEL variable in a legacy queryFilter, e.g. #systemProperties['user.name'].
        // Neither the variable nor its index is a column.
        i++;
        while (i < length && isIdentifierPart(sql.charAt(i))) {
          i++;
        }
        int next = skipWhitespace(sql, i);
        while (next < length && sql.charAt(next) == '[') {
          i = endOfIndex(sql, next);
          next = skipWhitespace(sql, i);
        }

      } else if (Character.isDigit(c)) {
        while (i < length && (Character.isLetterOrDigit(sql.charAt(i)) || sql.charAt(i) == '.')) {
          i++;
        }

      } else if (c == '"' || isIdentifierStart(c)) {
        // A path of plain or "quoted" segments: A.B.C, "A"."B" and "T".COL are each one
        // reference, whose first segment is the field.
        final int start = i;
        final List<Integer> segmentEnds = new ArrayList<>();
        i = endOfSegment(sql, i);
        segmentEnds.add(i);
        while (i + 1 < length && sql.charAt(i) == '.'
          && (sql.charAt(i + 1) == '"' || isIdentifierStart(sql.charAt(i + 1)))) {
          i = endOfSegment(sql, i + 1);
          segmentEnds.add(i);
        }
        final int firstSegmentEnd = segmentEnds.get(0);
        final boolean quoted = c == '"';

        final int next = skipWhitespace(sql, i);
        final boolean isCall = next < length && sql.charAt(next) == '(';

        if (isCall) {
          // A plain FUNCTION( is not a column. PATH.method( -- the SpEL NAME.startsWith('x')
          // a legacy queryFilter can hold -- is a column with a method called on it.
          if (segmentEnds.size() > 1) {
            final int pathEnd = segmentEnds.get(segmentEnds.size() - 2);
            tokens.add(new Token(sql, start, firstSegmentEnd, pathEnd));
          }
        } else if (!quoted && segmentEnds.size() == 1
          && KEYWORDS.contains(sql.substring(start, i).toUpperCase())) {
          // A reserved word; written quoted it would be a column.
        } else if (!isAfterAs(sql, start)) {
          // What follows AS is a type name (CAST(X AS VARCHAR)) or an alias, never a column.
          // Cheaper and safer than listing every SQL type name as a keyword.
          tokens.add(new Token(sql, start, firstSegmentEnd, i));
        }

      } else {
        i++;
      }
    }
    return tokens;
  }

  private static String valueIgnoreCase(final Map<String, String> map, final String key) {
    final String value = map.get(key);
    if (value != null) {
      return value;
    }
    for (final Map.Entry<String, String> entry : map.entrySet()) {
      if (entry.getKey().equalsIgnoreCase(key)) {
        return entry.getValue();
      }
    }
    return null;
  }

  private SqlIdentifierScanner() {
  }
}
