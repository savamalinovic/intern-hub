package com.internhub.company;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.*;
import java.io.IOException;

@WebFilter("/*")
public class AuthFilter implements Filter {
    @Override public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.equals("/login") || path.startsWith("/assets/")) { chain.doFilter(request, response); return; }
        response.setHeader("Cache-Control", "no-store, private");
        response.setHeader("Pragma", "no-cache");
        HttpSession session = request.getSession(false);
        BackendAuthClient client = session == null ? null : (BackendAuthClient) session.getAttribute(PortalSecurity.CLIENT);
        if (client == null) { response.sendRedirect(request.getContextPath() + "/login"); return; }
        try {
            JsonNode user = client.me();
            if (user == null) {
                session.invalidate(); response.sendRedirect(request.getContextPath() + "/login"); return;
            }
            if (!"COMPANY".equals(user.path("role").asText())) { response.sendError(403); return; }
            request.setAttribute("username", user.path("username").asText());
            request.setAttribute("role", user.path("role").asText());
            request.setAttribute("csrf", PortalSecurity.token(session));
            chain.doFilter(request, response);
        } catch (IOException ex) { response.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo."); }
    }
}
