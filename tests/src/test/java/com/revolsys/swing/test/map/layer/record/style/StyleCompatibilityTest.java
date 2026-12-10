package com.revolsys.swing.test.map.layer.record.style;

import java.util.Arrays;

import org.jeometry.common.data.type.DataTypes;
import org.jeometry.common.io.PathName;
import org.junit.Assert;
import org.junit.Test;

import com.revolsys.geometry.model.GeometryDataTypes;
import com.revolsys.record.schema.FieldDefinition;
import com.revolsys.record.schema.RecordDefinitionImpl;
import com.revolsys.swing.map.layer.record.style.StyleCompatibility;

/** Judging whether a saved style fits another layer. */
public class StyleCompatibilityTest {

  private static RecordDefinitionImpl recordDefinition(final String... fieldNames) {
    final RecordDefinitionImpl recordDefinition = new RecordDefinitionImpl(
      PathName.newPathName("/TEST"));
    for (final String fieldName : fieldNames) {
      recordDefinition.addField(new FieldDefinition(fieldName, DataTypes.STRING, false));
    }
    recordDefinition.addField(new FieldDefinition("GEOMETRY", GeometryDataTypes.LINE_STRING, false));
    return recordDefinition;
  }

  @Test
  public void cleanWhenFieldsAndGeometryMatch() {
    final StyleCompatibility result = StyleCompatibility.check(
      Arrays.asList("TRUCK_ROUTE_IND"), "LineString", recordDefinition("TRUCK_ROUTE_IND"),
      "LineString");
    Assert.assertTrue(result.isClean());
    Assert.assertFalse(result.isHasMissingFields());
    Assert.assertFalse(result.isGeometryTypeMismatch());
  }

  @Test
  public void missingFieldsAreListed() {
    final StyleCompatibility result = StyleCompatibility.check(
      Arrays.asList("TRUCK_ROUTE_IND", "HIGHWAY_ROUTE_1"), "LineString",
      recordDefinition("TRUCK_ROUTE_IND"), "LineString");
    Assert.assertTrue(result.isHasMissingFields());
    Assert.assertEquals(Arrays.asList("HIGHWAY_ROUTE_1"), result.getMissingFields());
    Assert.assertFalse(result.isClean());
  }

  @Test
  public void noRecordDefinitionMeansNothingResolves() {
    final StyleCompatibility result = StyleCompatibility.check(
      Arrays.asList("TRUCK_ROUTE_IND"), "LineString", null, "LineString");
    Assert.assertEquals(Arrays.asList("TRUCK_ROUTE_IND"), result.getMissingFields());
  }

  @Test
  public void geometryFamilyMismatchIsFlagged() {
    final StyleCompatibility result = StyleCompatibility.check(
      Arrays.asList("TRUCK_ROUTE_IND"), "Polygon", recordDefinition("TRUCK_ROUTE_IND"),
      "Point");
    Assert.assertTrue(result.isGeometryTypeMismatch());
    Assert.assertFalse(result.isHasMissingFields());
  }

  @Test
  public void multiVariantsAreTheSameFamily() {
    final StyleCompatibility result = StyleCompatibility.check(
      Arrays.asList("TRUCK_ROUTE_IND"), "LineString", recordDefinition("TRUCK_ROUTE_IND"),
      "MultiLineString");
    Assert.assertFalse(result.isGeometryTypeMismatch());
  }

  @Test
  public void unknownGeometryTypeIsNotAMismatch() {
    final StyleCompatibility result = StyleCompatibility.check(
      Arrays.asList("TRUCK_ROUTE_IND"), "", recordDefinition("TRUCK_ROUTE_IND"), "Point");
    Assert.assertFalse(result.isGeometryTypeMismatch());
  }
}
