package com.revolsys.core.test.record.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Assert;
import org.junit.Test;

import com.revolsys.record.query.SqlIdentifierScanner;
import com.revolsys.record.query.SqlIdentifierScanner.Token;

public class SqlIdentifierScannerTest {

  private static Map<String, String> mapping(final String... pairs) {
    final Map<String, String> mapping = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      mapping.put(pairs[i], pairs[i + 1]);
    }
    return mapping;
  }

  private static String rewriteAll(final String sql, final Map<String, String> mapping) {
    return SqlIdentifierScanner.rewrite(sql, mapping);
  }

  private static List<String> tokenText(final String sql) {
    final List<String> texts = new ArrayList<>();
    for (final Token token : SqlIdentifierScanner.tokens(sql)) {
      texts.add(token.getText());
    }
    return texts;
  }

  @Test
  public void commentsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("A"), tokenText("A = 1 -- TRUCK_ROUTE_IND\n"));
    Assert.assertEquals(Arrays.asList("A"), tokenText("A /* TRUCK_ROUTE_IND */ = 1"));
  }

  @Test
  public void dottedPathIsOneTokenWithFirstSegment() {
    final List<Token> tokens = SqlIdentifierScanner
      .tokens("STRUCTURED_NAME_1_ID.FULL_NAME = 'x'");
    Assert.assertEquals(1, tokens.size());
    Assert.assertEquals("STRUCTURED_NAME_1_ID.FULL_NAME", tokens.get(0).getText());
    Assert.assertEquals("STRUCTURED_NAME_1_ID", tokens.get(0).getFirstSegment());
    Assert.assertEquals("FULL_NAME", tokens.get(0).getRemainder());
  }

  @Test
  public void functionNamesAreNotColumns() {
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("UPPER(NAME) LIKE 'A%'"));
  }

  @Test
  public void keywordsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("FROM_VEHICLE_MAX_WEIGHT_KG", "TO_VEHICLE_MAX_WEIGHT_KG"),
      tokenText("NOT FROM_VEHICLE_MAX_WEIGHT_KG IS NULL OR NOT TO_VEHICLE_MAX_WEIGHT_KG IS NULL"));
  }

  @Test
  public void literalMatchingAFieldNameIsNotRewritten() {
    // The whole point of scanning rather than replaceAll.
    Assert.assertEquals("B = 'A'", rewriteAll("A = 'A'", mapping("A", "B")));
  }

  @Test
  public void numbersAreNotColumns() {
    Assert.assertEquals(Arrays.asList("SPEED_LIMIT"), tokenText("SPEED_LIMIT > 80.5"));
  }

  @Test
  public void realTransportLineFilterIsScanned() {
    Assert.assertEquals(Arrays.asList("TRUCK_ROUTE_IND"),
      tokenText("TRUCK_ROUTE_IND = 'Yes'"));
    Assert.assertEquals(Arrays.asList("HIGHWAY_ROUTE_1"),
      tokenText("NOT HIGHWAY_ROUTE_1 IS NULL"));
  }

  @Test
  public void rewritePreservesWhitespaceAndRemainder() {
    Assert.assertEquals("NEW_ID.FULL_NAME   =   'x'",
      rewriteAll("OLD_ID.FULL_NAME   =   'x'", mapping("OLD_ID", "NEW_ID")));
  }

  @Test
  public void rewriteIsCaseInsensitiveOnTheFieldName() {
    Assert.assertEquals("B = 1", rewriteAll("a = 1", mapping("A", "B")));
  }

  @Test
  public void rewriteLeavesUnmappedColumnsAlone() {
    Assert.assertEquals("B = 1 AND C = 2", rewriteAll("A = 1 AND C = 2", mapping("A", "B")));
  }

  @Test
  public void stringLiteralIsNotAColumn() {
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("NAME = 'TRUCK_ROUTE_IND'"));
  }

  @Test
  public void escapedQuoteInsideLiteralIsHandled() {
    Assert.assertEquals(Arrays.asList("NAME", "B"), tokenText("NAME = 'it''s A' AND B = 1"));
  }

  @Test
  public void templateVariablesAreNotColumns() {
    // RecordDefinitionSqlFilter expands {username} as a UriTemplate variable.
    Assert.assertEquals(Arrays.asList("MODIFY_PARTNER_ORG_ID"),
      tokenText("MODIFY_PARTNER_ORG_ID = '{username}'"));
  }

  @Test
  public void castTypeNamesAreNotColumns() {
    Assert.assertEquals(Arrays.asList("FEATURE_CODE"),
      tokenText("CAST(FEATURE_CODE AS VARCHAR) = 'X'"));
    Assert.assertEquals(Arrays.asList("FEATURE_CODE"),
      tokenText("CAST(FEATURE_CODE AS NUMBER(10, 2)) > 1"));
  }

  @Test
  public void niladicFunctionsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("WHEN_UPDATED"),
      tokenText("WHEN_UPDATED < CURRENT_TIMESTAMP"));
  }

  @Test
  public void oraclePseudoColumnsAreReported() {
    // SYSDATE is a legal column name outside Oracle and nothing here tells the two apart,
    // so it is reported (and left unmapped) rather than risk hiding a real column.
    Assert.assertEquals(Arrays.asList("WHEN_UPDATED", "SYSDATE"),
      tokenText("WHEN_UPDATED < SYSDATE"));
  }

  @Test
  public void operatorWordsAreColumnsExceptAfterAnOperand() {
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("NAME ILIKE 'a%'"));
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("NAME NOT ILIKE 'a%'"));
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("NAME LIKE 'a!%' ESCAPE '!'"));
    Assert.assertEquals(Arrays.asList("A", "B"), tokenText("A NOT BETWEEN 1 AND 2 OR B = 1"));
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("UPPER(NAME) COLLATE \"C\" = 'A'"));

    // The same words where an operand belongs are columns.
    Assert.assertEquals(Arrays.asList("ESCAPE"), tokenText("ESCAPE = 'Y'"));
    Assert.assertEquals(Arrays.asList("A", "ESCAPE"), tokenText("A = 1 AND ESCAPE = 'Y'"));
    Assert.assertEquals(Arrays.asList("A", "NULLS"), tokenText("A = 1 AND NOT (NULLS > 2)"));
    Assert.assertEquals(Arrays.asList("MINUS", "ILIKE"), tokenText("MINUS = 1 OR ILIKE = 2"));
    Assert.assertEquals("ESCAPE_IND = 'Y'",
      rewriteAll("ESCAPE = 'Y'", mapping("ESCAPE", "ESCAPE_IND")));
  }

  @Test
  public void unknownIsAColumnExceptAfterIs() {
    Assert.assertEquals(Arrays.asList("FLAG"), tokenText("FLAG IS UNKNOWN"));
    Assert.assertEquals(Arrays.asList("FLAG"), tokenText("FLAG IS NOT UNKNOWN"));
    Assert.assertEquals(Arrays.asList("UNKNOWN"), tokenText("UNKNOWN = 'Y'"));
    Assert.assertEquals(Arrays.asList("A", "UNKNOWN"), tokenText("A IS NULL AND NOT UNKNOWN"));
  }

  @Test
  public void speLWordOperatorsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("NAME matches '^Hwy.*'"));
    Assert.assertEquals(Arrays.asList("A", "B"), tokenText("A lt 5 and B ge 2"));
    Assert.assertEquals(Arrays.asList("LT"), tokenText("LT = 5"));
  }

  @Test
  public void schemaOfAFunctionIsNotAColumn() {
    Assert.assertEquals(Arrays.asList("GEOMETRY"),
      tokenText("MDSYS.SDO_RELATE(GEOMETRY, 'x') = 'TRUE'"));
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("public.unaccent(NAME) = 'a'"));
  }

  @Test
  public void parametersAndCastsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("OWNER"), tokenText("OWNER = :username"));
    Assert.assertEquals(Arrays.asList("CODE", "B"), tokenText("CODE::text = 'A' AND B = 1"));
    Assert.assertEquals(Arrays.asList("CODE"), tokenText("CODE :: pg_catalog.varchar = 'A'"));
  }

  @Test
  public void subqueryKeywordsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("TRANSPORT_LINE_ID", "ID", "T", "T.FLAG"),
      tokenText("TRANSPORT_LINE_ID IN (SELECT ID FROM T WHERE T.FLAG = 'Y')"));
  }

  private static List<String> fieldNames(final String sql) {
    final List<String> names = new ArrayList<>();
    for (final Token token : SqlIdentifierScanner.tokens(sql)) {
      names.add(token.getFirstSegment());
    }
    return names;
  }

  @Test
  public void quotedColumnsAreReportedUnquoted() {
    Assert.assertEquals(Arrays.asList("TRACK_NAME"), fieldNames("\"TRACK_NAME\" = 'SkyTrain'"));
    Assert.assertEquals(Arrays.asList("say \"hi\""), fieldNames("\"say \"\"hi\"\"\" = 1"));
    Assert.assertEquals(Arrays.asList("GROUP"), fieldNames("\"GROUP\" = 'A'"));
  }

  @Test
  public void aDotInsideQuotesIsPartOfTheName() {
    final List<Token> tokens = SqlIdentifierScanner.tokens("\"A.B\" = 1");
    Assert.assertEquals(1, tokens.size());
    Assert.assertEquals("A.B", tokens.get(0).getFirstSegment());
    Assert.assertNull(tokens.get(0).getRemainder());
  }

  @Test
  public void aDotAfterAClosingQuoteContinuesThePath() {
    final List<Token> tokens = SqlIdentifierScanner.tokens("\"T\".COL = 1 AND A.\"B\" = 2");
    Assert.assertEquals(Arrays.asList("\"T\".COL", "A.\"B\""), tokenText("\"T\".COL = 1 AND A.\"B\" = 2"));
    Assert.assertEquals("T", tokens.get(0).getFirstSegment());
    Assert.assertEquals("COL", tokens.get(0).getRemainder());
    Assert.assertEquals("\"B\"", tokens.get(1).getRemainder());
  }

  @Test
  public void rewriteOfAQuotedColumnKeepsTheRemainder() {
    Assert.assertEquals("NEW_ID.\"FULL_NAME\" = 'x'",
      rewriteAll("\"OLD_ID\".\"FULL_NAME\" = 'x'", mapping("OLD_ID", "NEW_ID")));
  }

  @Test
  public void speLMethodCallOnAColumnFindsTheColumn() {
    Assert.assertEquals(Arrays.asList("NAME"), tokenText("NAME.startsWith('Hwy')"));
    Assert.assertEquals(Arrays.asList("A.B"), tokenText("A.B.contains('x')"));
    Assert.assertEquals("ROUTE.startsWith('Hwy')",
      rewriteAll("NAME.startsWith('Hwy')", mapping("NAME", "ROUTE")));
  }

  @Test
  public void speLVariablesAreNotColumns() {
    Assert.assertEquals(Arrays.asList("CREATED_BY"),
      tokenText("CREATED_BY == #systemProperties['user.name']"));
    Assert.assertEquals(Arrays.asList("A", "B"),
      tokenText("A = #map['x]y'] [ 'z' ] AND B = 1"));
  }

  @Test
  public void renamingToAReservedWordQuotesIt() {
    Assert.assertEquals("\"GROUP\" = 'A'", rewriteAll("STATUS = 'A'", mapping("STATUS", "GROUP")));
    Assert.assertEquals("\"order\" = 'A'", rewriteAll("STATUS = 'A'", mapping("STATUS", "order")));
    Assert.assertEquals("\"MY FIELD\" = 'A'",
      rewriteAll("STATUS = 'A'", mapping("STATUS", "MY FIELD")));
    Assert.assertEquals("STATUS_CODE = 'A'",
      rewriteAll("STATUS = 'A'", mapping("STATUS", "STATUS_CODE")));
  }

  @Test
  public void aWordAfterAsIsNeverRewritten() {
    // The AS rule must not leak backwards onto the column being cast.
    Assert.assertEquals("CAST(NEW_CODE AS VARCHAR) = 'VARCHAR'",
      rewriteAll("CAST(FEATURE_CODE AS VARCHAR) = 'VARCHAR'",
        mapping("FEATURE_CODE", "NEW_CODE", "VARCHAR", "WRONG")));
  }
}
