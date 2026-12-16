package com.revolsys.geopackage;

import java.util.Map;

import com.revolsys.jdbc.io.AbstractJdbcRecordStore;
import com.revolsys.jdbc.io.JdbcQueryIterator;
import com.revolsys.record.query.Query;

/**
 * Applies the query's offset and limit using SQLite's
 * <code>LIMIT n OFFSET m</code> syntax.
 */
public class GeoPackageJdbcQueryIterator extends JdbcQueryIterator {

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
      if (query.getSql() == null && query.getOrderBy().isEmpty()) {
        // Paging needs a stable order
        query = query.clone().addOrderById();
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
