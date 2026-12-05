package com.internhub.faculty;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Map;
import java.util.Properties;

@WebServlet(urlPatterns = {"/internships", "/internships/view"})
public class InternshipServlet extends HttpServlet {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private int pageSize;
    @Override public void init() throws ServletException {
        Properties p = new Properties();
        try (var stream = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (stream == null) throw new IOException("Missing configuration");
            p.load(stream);
            pageSize = Integer.parseInt(p.getProperty("portal.page-size", "10"));
            if (pageSize < 1 || pageSize > 50) throw new IllegalArgumentException("Invalid page size");
        } catch (IOException | IllegalArgumentException ex) { throw new ServletException("Invalid portal configuration", ex); }
    }
    @Override protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException, ServletException {
        boolean detail = req.getServletPath().endsWith("/view");
        String path = "/api/faculty/internships";
        if (detail) {
            try { long id = Long.parseLong(req.getParameter("id")); if (id <= 0) throw new NumberFormatException(); path += "/" + id; }
            catch (NumberFormatException ex) { res.sendError(400); return; }
        } else {
            int page;
            try { page = Math.max(0, Math.min(Integer.parseInt(req.getParameter("page")), 1000000)); }
            catch (NumberFormatException ex) { page = 0; }
            path += "?page=" + page + "&size=" + pageSize;
        }
        try {
            BackendAuthClient client = (BackendAuthClient) req.getSession().getAttribute(PortalSecurity.CLIENT);
            BackendAuthClient.Result result = client.get(path);
            if (result.status() == 401) { req.getSession().invalidate(); res.sendRedirect(req.getContextPath() + "/login"); return; }
            if (result.status() == 403) { res.sendError(403); return; }
            if (result.status() == 404) { res.setStatus(404); req.setAttribute("error", "Praksa nije pronađena."); req.getRequestDispatcher("/WEB-INF/views/error.jsp").forward(req, res); return; }
            if (result.status() != 200 || result.body() == null) { res.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo."); return; }
            req.setAttribute("data", MAPPER.convertValue(result.body(), Map.class));
            req.getRequestDispatcher("/WEB-INF/views/internship-" + (detail ? "detail" : "list") + ".jsp").forward(req, res);
        } catch (IOException ex) { res.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo."); }
    }
}
