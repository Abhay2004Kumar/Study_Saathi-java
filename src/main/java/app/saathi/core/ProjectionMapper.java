package app.saathi.core;

import com.fasterxml.jackson.databind.*;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps JDBC projections to explicit response fields. Request binding remains strict. */
@Component
public class ProjectionMapper {
  private final ObjectMapper mapper;

  public ProjectionMapper(ObjectMapper mapper) {
    this.mapper = mapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
  }

  public <T> T one(Row row, Class<T> type) {
    return mapper.convertValue(row, type);
  }

  public <T> List<T> list(List<Row> rows, Class<T> type) {
    return rows.stream().map(row -> one(row, type)).toList();
  }
}
