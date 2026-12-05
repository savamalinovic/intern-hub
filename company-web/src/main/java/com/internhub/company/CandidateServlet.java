package com.internhub.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Map;
import java.util.Properties;
import java.io.InputStream;

@WebServlet(urlPatterns = {"/candidates", "/candidates/cv", "/candidates/photo", "/candidates/pdf", "/candidates/decision"})
public class CandidateServlet extends HttpServlet {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DECISION_FLASH = "candidateDecisionFlash";
    private record DecisionFlash(long internshipId, int page, boolean conflict, String message) {}
    private int pageSize;
    @Override public void init() throws ServletException {
        Properties properties = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (in == null) throw new IOException("Missing configuration");
            properties.load(in);
            pageSize = Integer.parseInt(properties.getProperty("cv.candidates.page-size", "10").trim());
            if (pageSize < 1 || pageSize > 50) throw new IllegalArgumentException("Invalid candidate page size");
        } catch (IOException | IllegalArgumentException ex) { throw new ServletException("Invalid candidate configuration", ex); }
    }
    private Long number(String value, boolean allowZero) {
        try { long n = Long.parseLong(value); return n >= (allowZero ? 0 : 1) ? n : null; }
        catch (RuntimeException ex) { return null; }
    }
    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        String path = req.getServletPath();
        if (path.equals("/candidates/decision")) { resp.sendError(405); return; }
        boolean listing = path.equals("/candidates");
        Long id = number(req.getParameter(listing ? "internshipId" : "applicationId"), false);
        Long page = req.getParameter("page") == null ? 0L : number(req.getParameter("page"), true);
        if (id == null || page == null || page > Integer.MAX_VALUE) { resp.sendError(400); return; }
        BackendAuthClient client = (BackendAuthClient) req.getSession(false).getAttribute(PortalSecurity.CLIENT);
        try {
            String api = listing ? "/api/company/internships/" + id + "/candidates?page=" + page + "&size=" + pageSize : "/api/company/applications/" + id + "/cv";
            if (path.equals("/candidates/photo") || path.equals("/candidates/pdf")) {
                boolean photo = path.endsWith("photo");
                var result = client.getBinary(api + (photo ? "/photo" : ".pdf"));
                if (!status(req, resp, result.status())) return;
                String type = result.contentType().split(";", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
                if (photo && !type.equals("image/jpeg") && !type.equals("image/png")) { resp.sendError(503); return; }
                resp.setContentType(photo ? type : "application/pdf");
                if (!photo) resp.setHeader("Content-Disposition", "attachment; filename=\"cv.pdf\"");
                resp.setContentLength(result.body().length); resp.getOutputStream().write(result.body()); return;
            }
            var result = client.get(api);
            if (!status(req, resp, result.status())) return;
            if (result.body() == null) { resp.sendError(503); return; }
            req.setAttribute(listing ? "listing" : "cv", MAPPER.convertValue(result.body(), Map.class));
            req.setAttribute(listing ? "internshipId" : "applicationId", id);
            if (listing) {
                HttpSession session = req.getSession(false);
                synchronized (session) {
                    Object value = session.getAttribute(DECISION_FLASH);
                    if (value instanceof DecisionFlash flash && flash.internshipId() == id && flash.page() == page.intValue()) {
                        session.removeAttribute(DECISION_FLASH);
                        req.setAttribute("decisionMessage", flash.message());
                        req.setAttribute("decisionConflict", flash.conflict());
                    }
                }
            }
            req.getRequestDispatcher("/WEB-INF/views/" + (listing ? "candidates" : "candidate-cv") + ".jsp").forward(req, resp);
        } catch (IOException ex) { failure(req, resp, ex); }
    }
    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        if (!PortalSecurity.valid(req.getSession(false), req.getParameter("csrf"))) { resp.sendError(403); return; }
        if (!req.getServletPath().equals("/candidates/decision")) { resp.sendError(405); return; }
        Long applicationId = number(req.getParameter("applicationId"), false);
        Long internshipId = number(req.getParameter("internshipId"), false);
        Long page = req.getParameter("page") == null ? 0L : number(req.getParameter("page"), true);
        String decision = req.getParameter("status");
        if (applicationId == null || internshipId == null || page == null || page > Integer.MAX_VALUE
                || !("ACCEPTED".equals(decision) || "REJECTED".equals(decision))) { resp.sendError(400); return; }
        BackendAuthClient client = (BackendAuthClient) req.getSession(false).getAttribute(PortalSecurity.CLIENT);
        try {
            // Navigation fields never establish application ownership; the backend authorizes the application ID.
            var result = client.mutate("POST", "/api/company/applications/" + applicationId + "/decision", Map.of("status", decision));
            if (result.status() == 409) {
                redirect(req, resp, internshipId, page.intValue(), true,
                        "O prijavi je već odlučeno. Lista je osvježena, a odluka nije promijenjena.");
                return;
            }
            if (!status(req, resp, result.status())) return;
            if (result.body() == null || !result.body().path("internship").path("id").canConvertToLong()
                    || result.body().path("internship").path("id").asLong() < 1) { resp.sendError(503); return; }
            long actualInternshipId = result.body().path("internship").path("id").asLong();
            redirect(req, resp, actualInternshipId, actualInternshipId == internshipId ? page.intValue() : 0, false,
                    "ACCEPTED".equals(decision) ? "Prijava je prihvaćena." : "Prijava je odbijena.");
        } catch (IOException ex) { failure(req, resp, ex); }
    }
    private void redirect(HttpServletRequest req, HttpServletResponse resp, long internshipId, int page, boolean conflict, String message) {
        req.getSession(false).setAttribute(DECISION_FLASH, new DecisionFlash(internshipId, page, conflict, message));
        resp.setStatus(HttpServletResponse.SC_SEE_OTHER);
        resp.setHeader("Location", req.getContextPath() + "/candidates?internshipId=" + internshipId + "&page=" + page);
    }
    private void failure(HttpServletRequest req, HttpServletResponse resp, IOException exception) throws IOException {
        if (exception instanceof BackendAuthClient.BackendException backend && !status(req, resp, backend.status)) return;
        resp.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
    }
    private boolean status(HttpServletRequest req, HttpServletResponse resp, int status) throws IOException {
        if (status == 200) return true;
        if (status == 401) { req.getSession().invalidate(); resp.sendRedirect(req.getContextPath() + "/login"); }
        else if (status == 404 || status == 403) resp.sendError(status);
        else resp.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
        return false;
    }
}
