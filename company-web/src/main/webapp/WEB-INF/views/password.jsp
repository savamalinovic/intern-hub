<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="sr-Latn"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Promjena lozinke | InternHub</title><link rel="stylesheet" href="<c:url value='/assets/styles.css'/>"><script defer src="<c:url value='/assets/password.js'/>"></script></head>
<body><%@ include file="header.jspf" %><main class="tracking-workspace">
  <h1>Promjena lozinke</h1>
  <p>Promjena lozinke odjavljuje sve sesije kompanije. Zatim se prijavite novom lozinkom.</p>
  <section class="tracking-section tracking-form-section">
    <c:if test="${not empty error}"><p role="alert"><c:out value="${error}"/></p></c:if>
    <form id="password-form" class="evaluation-form" method="post" action="<c:url value='/password'/>">
      <input type="hidden" name="csrf" value="<c:out value='${csrf}'/>">
      <label for="currentPassword">Trenutna lozinka</label>
      <input id="currentPassword" name="currentPassword" type="password" maxlength="128" required autocomplete="current-password">
      <label for="newPassword">Nova lozinka</label>
      <input id="newPassword" name="newPassword" type="password" maxlength="128" required autocomplete="new-password" aria-describedby="password-help">
      <label for="confirmPassword">Potvrda nove lozinke</label>
      <input id="confirmPassword" name="confirmPassword" type="password" maxlength="128" required autocomplete="new-password">
      <p id="password-help" class="hint">Najviše 72 UTF-8 bajta. Slova sa dijakritičkim znacima mogu zauzimati više bajtova.</p>
      <button type="submit">Promjena lozinke</button>
    </form>
  </section>
</main></body></html>
