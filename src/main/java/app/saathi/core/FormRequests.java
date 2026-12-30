package app.saathi.core;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.io.IOException;
import java.util.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.*;
import org.springframework.http.converter.*;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Also accept Express-style form posts, including indexed syllabus and quiz arrays. */
@Configuration
public class FormRequests implements WebMvcConfigurer {
  public interface Form {}

  private final ObjectMapper mapper;

  FormRequests(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
    converters.add(0, new FormReader(mapper));
  }

  private static final class FormReader extends AbstractHttpMessageConverter<Object> {
    private final ObjectMapper mapper;
    private final FormHttpMessageConverter forms = new FormHttpMessageConverter();

    FormReader(ObjectMapper mapper) {
      super(MediaType.APPLICATION_FORM_URLENCODED);
      this.mapper = mapper;
    }

    @Override
    protected boolean supports(Class<?> type) {
      return Form.class.isAssignableFrom(type) || type.isRecord();
    }

    @Override
    public boolean canWrite(Class<?> type, MediaType media) {
      return false;
    }

    @Override
    protected void writeInternal(Object value, HttpOutputMessage output) {
      throw new UnsupportedOperationException();
    }

    @Override
    protected Object readInternal(Class<?> type, HttpInputMessage input) throws IOException {
      var data = mapper.createObjectNode();
      try {
        forms
            .read(null, input)
            .forEach(
                (key, values) -> {
                  if (values.size() != 1) throw new IllegalArgumentException();
                  var path = key.replace("]", "").split("\\[");
                  if (path.length > 10) throw new IllegalArgumentException();
                  add(data, path, 0, values.get(0));
                });
        return mapper.treeToValue(data, type);
      } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException ex) {
        throw new HttpMessageNotReadableException("Invalid form", ex, input);
      }
    }

    private static void add(ObjectNode parent, String[] path, int offset, String value) {
      String field = path[offset];
      if (offset == path.length - 1) {
        parent.put(field, value);
        return;
      }
      String next = path[offset + 1];
      if (next.matches("[0-9]+")) {
        int index = Integer.parseInt(next);
        if (index > 999 || offset + 2 >= path.length) throw new IllegalArgumentException();
        if (!parent.has(field)) parent.putArray(field);
        if (!(parent.get(field) instanceof ArrayNode array) || index > array.size())
          throw new IllegalArgumentException();
        if (index == array.size()) array.addObject();
        add((ObjectNode) array.get(index), path, offset + 2, value);
      } else {
        if (!parent.has(field)) parent.putObject(field);
        if (!(parent.get(field) instanceof ObjectNode object)) throw new IllegalArgumentException();
        add(object, path, offset + 1, value);
      }
    }
  }
}
