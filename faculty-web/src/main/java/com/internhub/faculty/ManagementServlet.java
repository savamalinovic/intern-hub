package com.internhub.faculty;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@WebServlet(urlPatterns = {"/students", "/students/new", "/students/edit", "/students/delete", "/students/import", "/companies", "/companies/new", "/companies/status"})
@MultipartConfig(maxFileSize = 1048576, maxRequestSize = 1100000)
public class ManagementServlet extends HttpServlet {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private int pageSize;
    private long uploadLimit;
    @Override public void init() throws ServletException {
        java.util.Properties properties = new java.util.Properties();
        try (var stream = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (stream == null) throw new IOException("Missing configuration");
            properties.load(stream);
            pageSize = Integer.parseInt(properties.getProperty("portal.page-size", "10"));
            uploadLimit = Long.parseLong(properties.getProperty("portal.csv-max-bytes", "1048576"));
            if (pageSize < 1 || pageSize > 100 || uploadLimit < 1 || uploadLimit > 1048576) throw new IllegalArgumentException("Invalid portal limits");
        } catch (IOException | IllegalArgumentException ex) { throw new ServletException("Invalid portal configuration", ex); }
    }
    private BackendAuthClient client(HttpServletRequest request) { return (BackendAuthClient) request.getSession().getAttribute(PortalSecurity.CLIENT); }
    private void view(HttpServletRequest req, HttpServletResponse res, String name) throws ServletException, IOException { req.getRequestDispatcher("/WEB-INF/views/" + name + ".jsp").forward(req, res); }
    private boolean status(HttpServletRequest req, HttpServletResponse res, BackendAuthClient.Result result) throws IOException {
        int code = result.status();
        if (code >= 200 && code < 300) return true;
        if (code == 401) { req.getSession().invalidate(); res.sendRedirect(req.getContextPath() + "/login"); return false; }
        if (code == 403) { res.sendError(403); return false; }
        if (code == 400 || code == 404 || code == 409) {
            res.setStatus(code);
            String error = result.body() == null ? "" : result.body().path("error").asText("");
            req.setAttribute("error", error.isBlank() ? "Zahtjev nije izvršen. Provjerite podatke i pokušajte ponovo." : error);
            if (result.body() != null && result.body().path("errors").isArray()) req.setAttribute("rowErrors", MAPPER.convertValue(result.body().path("errors"), java.util.List.class));
            return false;
        }
        res.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo."); return false;
    }
    private boolean stopped(HttpServletResponse res) { return res.isCommitted() || res.getStatus() == 403 || res.getStatus() >= 500 || res.getStatus() == 302; }
    private long id(HttpServletRequest req) { try { long id = Long.parseLong(req.getParameter("id")); return id > 0 ? id : -1; } catch (Exception ex) { return -1; } }
    private int page(HttpServletRequest req) { try { int p = Integer.parseInt(req.getParameter("page")); return Math.max(0, Math.min(p, 1000000)); } catch (Exception ex) { return 0; } }
    private void list(HttpServletRequest req, HttpServletResponse res, String kind) throws IOException, ServletException {
        BackendAuthClient.Result result = client(req).get("/api/faculty/" + kind + "?page=" + page(req) + "&size=" + pageSize);
        if (!status(req, res, result)) { if (!stopped(res)) view(req, res, "error"); return; }
        req.setAttribute("data", MAPPER.convertValue(result.body(), Map.class)); req.setAttribute("kind", kind);
        Object flash = req.getSession().getAttribute("flash"); req.getSession().removeAttribute("flash"); req.setAttribute("flash", flash);
        view(req, res, "list");
    }
    @Override protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException, ServletException {
        try {
            String path = req.getServletPath();
            switch (path) {
                case "/students", "/companies" -> list(req, res, path.substring(1));
                case "/students/new", "/companies/new" -> { req.setAttribute("kind", path.split("/")[1]); view(req, res, "form"); }
                case "/students/edit" -> {
                    long id = id(req); if (id < 0) { res.sendError(400); return; }
                    BackendAuthClient.Result result = client(req).get("/api/faculty/students/" + id);
                    if (!status(req, res, result)) { if (!stopped(res)) view(req, res, "error"); return; }
                    req.setAttribute("values", MAPPER.convertValue(result.body(), Map.class)); req.setAttribute("kind", "students"); req.setAttribute("editing", true); view(req, res, "form");
                }
                case "/students/import" -> view(req, res, "import");
                default -> res.sendError(405);
            }
        } catch (BackendAuthClient.BackendException ex) { backendException(req, res, ex); }
    }
    private void backendException(HttpServletRequest req, HttpServletResponse res, BackendAuthClient.BackendException ex) throws IOException {
        if (ex.status == 401) { req.getSession().invalidate(); res.sendRedirect(req.getContextPath() + "/login"); }
        else if (ex.status == 403) res.sendError(403); else res.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
    }
    private boolean validFields(Map<String, Object> values, String[] fields) {
        Map<String, Integer> limits = Map.of("username", 100, "password", 72, "indexNumber", 40, "firstName", 100, "lastName", 100, "name", 200, "email", 254, "description", 10000, "address", 300);
        for (String field : fields) {
            String v = (String) values.get(field);
            boolean optional = field.equals("description") || field.equals("address");
            if ((!optional && (v == null || v.isBlank())) || (v != null && v.length() > limits.get(field))) return false;
        }
        String password = (String) values.get("password");
        return password == null || (password.length() >= 8 && password.length() <= 72 && password.getBytes(StandardCharsets.UTF_8).length <= 72);
    }
    @Override protected void doPost(HttpServletRequest req, HttpServletResponse res) throws IOException, ServletException {
        req.setCharacterEncoding("UTF-8");
        try {
            if (!PortalSecurity.valid(req.getSession(false), req.getParameter("csrf"))) { res.sendError(403); return; }
            String path = req.getServletPath();
            if (path.equals("/students/import")) {
                Part file = req.getPart("file");
                if (file == null || file.getSize() == 0 || file.getSize() > uploadLimit) { res.setStatus(400); req.setAttribute("error", "Izaberite CSV datoteku do 1 MB."); view(req, res, "import"); return; }
                BackendAuthClient.Result result; try (var in = file.getInputStream()) { result = client(req).upload("/api/faculty/students/import", in.readAllBytes()); }
                if (!status(req, res, result)) { if (!stopped(res)) view(req, res, "import"); return; }
                req.getSession().setAttribute("flash", "Uvezeno studenata: " + result.body().path("imported").asInt() + "."); res.sendRedirect(req.getContextPath() + "/students"); return;
            }
            if (path.equals("/students/delete") || path.equals("/companies/status")) {
                long id = id(req); if (id < 0) { res.sendError(400); return; }
                boolean deletion = path.equals("/students/delete");
                if (deletion && !"yes".equals(req.getParameter("confirm"))) { res.sendError(400, "Prvo potvrdite brisanje."); return; }
                String active = req.getParameter("active"); if (!deletion && !"true".equals(active) && !"false".equals(active)) { res.sendError(400); return; }
                BackendAuthClient.Result result = client(req).mutate(deletion ? "DELETE" : "PATCH", "/api/faculty/" + (deletion ? "students/" : "companies/") + id + (deletion ? "" : "/status"), deletion ? null : Map.of("active", Boolean.parseBoolean(active)));
                if (!status(req, res, result)) { if (!stopped(res)) view(req, res, "error"); return; }
                req.getSession().setAttribute("flash", deletion ? "Student je obrisan." : "Status kompanije je izmijenjen."); res.sendRedirect(req.getContextPath() + (deletion ? "/students" : "/companies")); return;
            }
            boolean company = path.equals("/companies/new"), editing = path.equals("/students/edit");
            if (!company && !editing && !path.equals("/students/new")) { res.sendError(405); return; }
            long id = editing ? id(req) : -1; if (editing && id < 0) { res.sendError(400); return; }
            Map<String,Object> values = new LinkedHashMap<>();
            String[] fields = company ? new String[]{"username", "password", "name", "email", "description", "address"} : editing ? new String[]{"indexNumber", "firstName", "lastName", "email"} : new String[]{"username", "password", "indexNumber", "firstName", "lastName", "email"};
            for (String field : fields) values.put(field, req.getParameter(field));
            if (company) values.put("active", "true".equals(req.getParameter("active")));
            req.setAttribute("kind", company ? "companies" : "students"); req.setAttribute("editing", editing);
            Map<String,Object> display = new LinkedHashMap<>(values); display.remove("password"); if (editing) display.put("id", id); req.setAttribute("values", display);
            if (!validFields(values, fields)) { res.setStatus(400); req.setAttribute("error", "Provjerite obavezna polja. Lozinka mora imati 8–72 znaka i najviše 72 UTF-8 bajta."); view(req, res, "form"); return; }
            BackendAuthClient.Result result = client(req).mutate(editing ? "PUT" : "POST", "/api/faculty/" + (company ? "companies" : "students") + (editing ? "/" + id : ""), values);
            if (!status(req, res, result)) { if (!stopped(res)) view(req, res, "form"); return; }
            req.getSession().setAttribute("flash", editing ? "Podaci o studentu su izmijenjeni." : company ? "Kompanija je dodata." : "Student je dodat."); res.sendRedirect(req.getContextPath() + (company ? "/companies" : "/students"));
        } catch (IllegalStateException ex) { res.setStatus(400); req.setAttribute("error", "Datoteka je prevelika. Ograničenje je 1 MB."); view(req, res, "import"); }
        catch (BackendAuthClient.BackendException ex) { backendException(req, res, ex); }
    }
}
