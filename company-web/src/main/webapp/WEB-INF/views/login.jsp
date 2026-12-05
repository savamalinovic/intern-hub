<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html><html lang="sr-Latn"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Prijava | InternHub</title><link rel="stylesheet" href="<c:url value='/assets/styles.css'/>"><script defer src="<c:url value='/assets/validation.js'/>"></script></head>
<body><header class="site-header"><div class="header-inner"><span class="portal-label">Portal kompanije</span></div></header>
<main><section class="card login-card"><h1>Prijava</h1><c:if test="${param.passwordChanged eq '1'}"><p class="notice" role="status">Lozinka je promijenjena. Prijavite se novom lozinkom.</p></c:if><c:if test="${not empty error}"><p role="alert"><c:out value="${error}"/></p></c:if>
<form method="post" action="<c:url value='/login'/>"><input type="hidden" name="csrf" value="<c:out value='${csrf}'/>">
<p><label for="username">Korisničko ime</label><br><input id="username" name="username" value="<c:out value='${username}'/>" maxlength="100" required autocomplete="username"></p>
<p><label for="password">Lozinka</label><br><input id="password" name="password" type="password" maxlength="72" required autocomplete="current-password"></p><button type="submit">Prijava</button></form></section></main></body></html>
