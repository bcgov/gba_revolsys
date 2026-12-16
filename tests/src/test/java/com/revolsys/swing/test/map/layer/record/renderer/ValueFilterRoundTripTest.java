package com.revolsys.swing.test.map.layer.record.renderer;

import java.util.function.Predicate;

import org.junit.Assert;
import org.junit.Test;

import com.revolsys.collection.map.MapEx;
import com.revolsys.io.map.MapObjectFactory;
import com.revolsys.record.filter.MultipleAttributeValuesFilter;
import com.revolsys.record.io.format.json.JsonObject;
import com.revolsys.swing.map.layer.record.renderer.AbstractRecordLayerRenderer;

/**
 * A valueFilter used to be lost on save: MultipleAttributeValuesFilter was neither a
 * MapSerializer nor a Map, so MapSerializer.toMapValue fell through to
 * DataTypes.toString(value) and wrote a Java map literal that could not be parsed back.
 * It also kept the "j:type" discriminator among its values, so test() compared a
 * non-existent field on every record and matched nothing.
 */
public class ValueFilterRoundTripTest {

  private static JsonObject valueFilterDefinition() {
    return JsonObject.hash()
      .addValue(MapObjectFactory.TYPE, "valueFilter")
      .addValue("TRUCK_ROUTE_IND", "Yes");
  }

  @Test
  public void serializesAsAParseableTypedMap() {
    final MultipleAttributeValuesFilter filter = fromDefinition(valueFilterDefinition());
    final JsonObject map = filter.toMap();

    Assert.assertEquals("valueFilter", MapObjectFactory.getType(map));
    Assert.assertEquals("Yes", map.getString("TRUCK_ROUTE_IND"));
  }

  @Test
  public void survivesAToMapToObjectRoundTrip() {
    final MultipleAttributeValuesFilter filter = fromDefinition(valueFilterDefinition());

    // valueFilter has no registered factory, so toObject hands the map straight back --
    // which is exactly what AbstractRecordLayerRenderer.getFilter expects to receive.
    final Object restored = MapObjectFactory.toObject(filter.toMap());
    Assert.assertTrue("expected a map, got " + restored, restored instanceof MapEx);

    // getFilter reads the "filter" key off a renderer map, so wrap the definition.
    final MapEx rendererMap = JsonObject.hash().addValue("filter", restored);
    final Predicate<MapEx> rebuilt = AbstractRecordLayerRenderer.getFilter(null, rendererMap);
    Assert.assertTrue(rebuilt instanceof MultipleAttributeValuesFilter);
    Assert.assertTrue(rebuilt.test(JsonObject.hash().addValue("TRUCK_ROUTE_IND", "Yes")));
    Assert.assertFalse(rebuilt.test(JsonObject.hash().addValue("TRUCK_ROUTE_IND", "No")));
  }

  /** The filter as the renderer builds it from a definition read from JSON. */
  private static MultipleAttributeValuesFilter fromDefinition(final JsonObject definition) {
    final Predicate<MapEx> filter = AbstractRecordLayerRenderer.getFilter(null,
      JsonObject.hash().addValue("filter", definition));
    Assert.assertTrue(filter instanceof MultipleAttributeValuesFilter);
    return (MultipleAttributeValuesFilter)filter;
  }

  @Test
  public void typeKeyIsNotTreatedAsAField() {
    // Before the fix this matched nothing at all, because "j:type" was compared as a field.
    final MultipleAttributeValuesFilter filter = fromDefinition(valueFilterDefinition());

    Assert.assertFalse(filter.getValues().containsKey(MapObjectFactory.TYPE));
    Assert.assertTrue(filter.test(JsonObject.hash().addValue("TRUCK_ROUTE_IND", "Yes")));
  }

  @Test
  public void aFieldCalledTypeIsKeptWhenJTypeIsPresent() {
    // With "j:type" present, MapObjectFactory.getType never reads "type", so it is a field.
    final MultipleAttributeValuesFilter filter = fromDefinition(
      JsonObject.hash().addValue(MapObjectFactory.TYPE, "valueFilter").addValue("type", "BRIDGE"));

    Assert.assertEquals("BRIDGE", filter.getValues().get("type"));
    Assert.assertTrue(filter.test(JsonObject.hash().addValue("type", "BRIDGE")));
    Assert.assertFalse(filter.test(JsonObject.hash().addValue("type", "TUNNEL")));
  }

  @Test
  public void legacyTypeKeyIsDroppedWhenThereIsNoJType() {
    final MultipleAttributeValuesFilter filter = fromDefinition(
      JsonObject.hash().addValue("type", "valueFilter").addValue("TRUCK_ROUTE_IND", "Yes"));

    Assert.assertFalse(filter.getValues().containsKey("type"));
    Assert.assertTrue(filter.test(JsonObject.hash().addValue("TRUCK_ROUTE_IND", "Yes")));
  }

  @Test
  public void aFilterBuiltInCodeKeepsAFieldCalledType() {
    // The constructor takes field values, not a definition: nothing is a discriminator.
    final MultipleAttributeValuesFilter filter = new MultipleAttributeValuesFilter(
      JsonObject.hash().addValue("type", "BRIDGE"));

    Assert.assertEquals("BRIDGE", filter.getValues().get("type"));
    Assert.assertFalse(filter.test(JsonObject.hash().addValue("type", "TUNNEL")));

    // Saved and read back, "j:type" is the discriminator and "type" is still the field.
    final MultipleAttributeValuesFilter restored = fromDefinition(filter.toMap());
    Assert.assertEquals("BRIDGE", restored.getValues().get("type"));
    Assert.assertFalse(restored.test(JsonObject.hash().addValue("type", "TUNNEL")));
  }
}
