package com.revolsys.swing.test.map.layer.record.style;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.junit.Assert;
import org.junit.Test;

import com.revolsys.collection.map.MapEx;
import com.revolsys.record.io.format.json.Json;
import com.revolsys.record.io.format.json.JsonObject;
import com.revolsys.spring.resource.Resource;
import com.revolsys.swing.map.layer.record.style.StyleFieldReference;
import com.revolsys.swing.map.layer.record.style.StyleFields;

/**
 * Exercises the field scan/remap against a real-world style: a Railway Tracks layer's
 * scaleStyle wrapping a filterStyle wrapping multipleStyles, with both an sqlFilter and
 * a [FIELD] text label.
 */
public class StyleFieldsTest {

  private static MapEx railwayTracksStyle() {
    final Resource resource = Resource.getResource(
      "classpath:com/revolsys/swing/test/map/layer/record/style/RailwayTracksStyle.json");
    Assert.assertTrue("fixture missing: " + resource, resource.exists());
    return Json.toMap(resource);
  }

  private static Map<String, String> mapping(final String... pairs) {
    final Map<String, String> mapping = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      mapping.put(pairs[i], pairs[i + 1]);
    }
    return mapping;
  }

  @Test
  public void collectsBreadcrumbForEachReference() {
    for (final StyleFieldReference reference : StyleFields.collect(railwayTracksStyle())) {
      if ("TRACK_NAME".equals(reference.getFieldName())) {
        Assert.assertEquals("Railways (By Scale) > < 1:80,000 (By Type) > Sky Train > Track Name",
          reference.getRendererPath());
        Assert.assertEquals(StyleFieldReference.Kind.TEXT_LABEL, reference.getKind());
      }
    }
  }

  @Test
  public void findsBothFilterAndLabelFields() {
    final Set<String> required = StyleFields.requiredFieldNames(railwayTracksStyle());
    Assert.assertTrue("missing sqlFilter column",
      required.contains("TRACK_USER1_ENGLISH_NAME"));
    Assert.assertTrue("missing textName field", required.contains("TRACK_NAME"));
    Assert.assertEquals(2, required.size());
  }

  @Test
  public void remapIsDeepAndLeavesTheOriginalAlone() {
    final MapEx original = railwayTracksStyle();
    final JsonObject remapped = StyleFields.remap(original, mapping("TRACK_NAME", "NEW_NAME"));

    Assert.assertTrue(StyleFields.requiredFieldNames(remapped).contains("NEW_NAME"));
    // the source map must not have been mutated
    Assert.assertTrue(StyleFields.requiredFieldNames(original).contains("TRACK_NAME"));
  }

  @Test
  public void remapRewritesBothFilterAndLabel() {
    final JsonObject remapped = StyleFields.remap(railwayTracksStyle(),
      mapping("TRACK_NAME", "NEW_NAME", "TRACK_USER1_ENGLISH_NAME", "NEW_TYPE"));

    final Set<String> required = StyleFields.requiredFieldNames(remapped);
    Assert.assertTrue(required.contains("NEW_NAME"));
    Assert.assertTrue(required.contains("NEW_TYPE"));
    Assert.assertFalse(required.contains("TRACK_NAME"));
    Assert.assertFalse(required.contains("TRACK_USER1_ENGLISH_NAME"));
  }

  @Test
  public void remapPreservesTheLabelsLiteralText() {
    final JsonObject remapped = StyleFields.remap(railwayTracksStyle(),
      mapping("TRACK_NAME", "NEW_NAME"));
    Assert.assertTrue("the ' Sky Train' literal after the token must survive",
      remapped.toString().contains("[NEW_NAME] Sky Train"));
  }

  @Test
  public void remapWithNoMappingIsACopy() {
    final MapEx original = railwayTracksStyle();
    final JsonObject copy = StyleFields.remap(original, mapping());
    Assert.assertEquals(StyleFields.requiredFieldNames(original),
      StyleFields.requiredFieldNames(copy));
  }

  @Test
  public void remapsDottedPathFirstSegmentOnly() {
    final JsonObject style = JsonObject.hash()
      .addValue("j:type", "textStyle")
      .addValue("name", "Label")
      .addValue("textName", "[STRUCTURED_NAME_1_ID.FULL_NAME]");
    final JsonObject remapped = StyleFields.remap(style,
      mapping("STRUCTURED_NAME_1_ID", "NAME_ID"));
    Assert.assertEquals("[NAME_ID.FULL_NAME]", remapped.getString("textName"));
  }

  @Test
  public void valueFilterKeysAreFoundAndRemapped() {
    final JsonObject style = JsonObject.hash()
      .addValue("j:type", "geometryStyle")
      .addValue("name", "Styled")
      .addValue("filter", JsonObject.hash()
        .addValue("j:type", "valueFilter")
        .addValue("TRUCK_ROUTE_IND", "Yes"));

    Assert.assertEquals(Set.of("TRUCK_ROUTE_IND"), StyleFields.requiredFieldNames(style));

    final JsonObject remapped = StyleFields.remap(style,
      mapping("TRUCK_ROUTE_IND", "IS_TRUCK"));
    final MapEx filter = remapped.getValue("filter");
    Assert.assertTrue(filter.containsKey("IS_TRUCK"));
    Assert.assertFalse(filter.containsKey("TRUCK_ROUTE_IND"));
    Assert.assertEquals("valueFilter", filter.getString("j:type"));
  }

  @Test
  public void unknownFilterTypesContributeNoFields() {
    final JsonObject style = JsonObject.hash()
      .addValue("j:type", "geometryStyle")
      .addValue("name", "Errors")
      .addValue("filter", JsonObject.hash().addValue("j:type", "applicationDefinedFilter"));
    Assert.assertTrue(StyleFields.requiredFieldNames(style).isEmpty());
  }
}
