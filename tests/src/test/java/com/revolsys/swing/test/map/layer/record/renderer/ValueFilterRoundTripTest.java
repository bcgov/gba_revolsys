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
    final MultipleAttributeValuesFilter filter = new MultipleAttributeValuesFilter(
      valueFilterDefinition());
    final JsonObject map = filter.toMap();

    Assert.assertEquals("valueFilter", MapObjectFactory.getType(map));
    Assert.assertEquals("Yes", map.getString("TRUCK_ROUTE_IND"));
  }

  @Test
  public void survivesAToMapToObjectRoundTrip() {
    final MultipleAttributeValuesFilter filter = new MultipleAttributeValuesFilter(
      valueFilterDefinition());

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

  @Test
  public void typeKeyIsNotTreatedAsAField() {
    // Before the fix this matched nothing at all, because "j:type" was compared as a field.
    final MultipleAttributeValuesFilter filter = new MultipleAttributeValuesFilter(
      valueFilterDefinition());

    Assert.assertFalse(filter.getValues().containsKey(MapObjectFactory.TYPE));
    Assert.assertTrue(filter.test(JsonObject.hash().addValue("TRUCK_ROUTE_IND", "Yes")));
  }

  @Test
  public void aFieldCalledTypeIsKeptWhenJTypeIsPresent() {
    // With "j:type" present, MapObjectFactory.getType never reads "type", so it is a field.
    final MultipleAttributeValuesFilter filter = new MultipleAttributeValuesFilter(
      JsonObject.hash().addValue(MapObjectFactory.TYPE, "valueFilter").addValue("type", "BRIDGE"));

    Assert.assertEquals("BRIDGE", filter.getValues().get("type"));
    Assert.assertTrue(filter.test(JsonObject.hash().addValue("type", "BRIDGE")));
    Assert.assertFalse(filter.test(JsonObject.hash().addValue("type", "TUNNEL")));
  }

  @Test
  public void legacyTypeKeyIsDroppedWhenThereIsNoJType() {
    final MultipleAttributeValuesFilter filter = new MultipleAttributeValuesFilter(
      JsonObject.hash().addValue("type", "valueFilter").addValue("TRUCK_ROUTE_IND", "Yes"));

    Assert.assertFalse(filter.getValues().containsKey("type"));
    Assert.assertTrue(filter.test(JsonObject.hash().addValue("TRUCK_ROUTE_IND", "Yes")));
  }
}
