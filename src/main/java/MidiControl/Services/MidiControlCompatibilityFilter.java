package MidiControl.Services;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;

public class MidiControlCompatibilityFilter implements Filter {
  private static final String LEGACY_PREFIX = "/MidiControl";

  @Override
  public void doFilter(
      ServletRequest request, ServletResponse response, FilterChain chain)
      throws IOException, ServletException {
    if (request instanceof HttpServletRequest httpRequest) {
      String uri = httpRequest.getRequestURI();
      if (uri.startsWith(LEGACY_PREFIX + "/")) {
        String rewrittenUri = uri.substring(LEGACY_PREFIX.length());
        httpRequest
            .getServletContext()
            .getRequestDispatcher(rewrittenUri)
            .forward(httpRequest, response);
        return;
      }
    }
    chain.doFilter(request, response);
  }
}
