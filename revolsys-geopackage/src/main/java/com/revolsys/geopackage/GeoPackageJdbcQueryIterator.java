package com.revolsys.geopackage;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.revolsys.jdbc.io.AbstractJdbcRecordStore;
import com.revolsys.jdbc.io.JdbcQueryIterator;
import com.revolsys.record.query.ColumnReference;
import com.revolsys.record.query.OrderBy;
import com.revolsys.record.query.Query;
import com.revolsys.record.query.QueryValue;
import com.revolsys.record.schema.FieldDefinition;
import com.revolsys.record.schema.RecordDefinition;

/**
 * Applies the query's offset and limit using SQLite's
 * <code>LIMIT n OFFSET m</code> syntax.
 */
public class GeoPackageJdbcQueryIterator extends JdbcQueryIterator {

  /**
   * Paging needs a total order, otherwise SQLite can return tied rows in a
   * different order for each page, so rows repeat or go missing. Adds the ID
   * fields after any existing order. If there are no ID fields (e.g. a view)
   * every column is added instead.
   */
  private static Query addStableOrder(final Query query) {
    final RecordDefinition recordDefinition = query.getRecordDefinition();
    if (recordDefinition == null) {
      return query;
    }
    List<FieldDefinition> keyFields = recordDefinition.getIdFields();
    if (keyFields.isEmpty()) {
      keyFields = recordDefinition.getFields();
    }

    final Set<String> orderedNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    for (final OrderBy order : query.getOrderBy()) {
      final QueryValue field = order.getField();
      if (field instanceof ColumnReference) {
        orderedNames.add(((ColumnReference)field).getName());
      }
    }

    Query stableQuery = query;
    for (final FieldDefinition field : keyFields) {
      // Skip fields already ordered so their direction is kept
      if (orderedNames.add(field.getName())) {
        if (stableQuery == query) {
          stableQuery = query.clone();
        }
        stableQuery.addOrderBy(field);
      }
    }
    return stableQuery;
  }

  public GeoPackageJdbcQueryIterator(final AbstractJdbcRecordStore recordStore, final Query query,
    final Map<String, Object> properties) {
    super(recordStore, query, properties);
  }

  @Override
  protected String getSql(Query query) {
    final int offset = query.getOffset();
    final int limit = query.getLimit();
    final boolean hasLimit = limit >= 0 && limit < Integer.MAX_VALUE;
    if (offset > 0 || hasLimit) {
      if (query.getSql() == null) {
        query = addStableOrder(query);
      }
      final StringBuilder sql = new StringBuilder(super.getSql(query));
      sql.append(" LIMIT ");
      if (hasLimit) {
        sql.append(limit);
      } else {
        sql.append(-1);
      }
      if (offset > 0) {
        sql.append(" OFFSET ");
        sql.append(offset);
      }
      return sql.toString();
    } else {
      return super.getSql(query);
    }
  }
}
