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
    Assert.assertEquals(Arrays.asList("WHEN_UPDATED"), tokenText("WHEN_UPDATED < SYSDATE"));
  }

  @Test
  public void subqueryKeywordsAreNotColumns() {
    Assert.assertEquals(Arrays.asList("TRANSPORT_LINE_ID", "ID", "T", "T.FLAG"),
      tokenText("TRANSPORT_LINE_ID IN (SELECT ID FROM T WHERE T.FLAG = 'Y')"));
  }

  @Test
  public void aWordAfterAsIsNeverRewritten() {
    // The AS rule must not leak backwards onto the column being cast.
    Assert.assertEquals("CAST(NEW_CODE AS VARCHAR) = 'VARCHAR'",
      rewriteAll("CAST(FEATURE_CODE AS VARCHAR) = 'VARCHAR'",
        mapping("FEATURE_CODE", "NEW_CODE", "VARCHAR", "WRONG")));
  }
}
