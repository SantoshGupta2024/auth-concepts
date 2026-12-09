<%@ include file="/WEB-INF/jspf/header.jspf" %>
<h2>Login</h2>
<% if (request.getParameter("expired") != null) { %>
  <p class="bad">Your session expired (or the id in your cookie is unknown to the server). Please log in again.</p>
<% } %>
<% if (request.getParameter("loggedOut") != null) { %>
  <p class="ok">Logged out: the server-side session was invalidated. Your browser may still hold the old JSESSIONID value, but it now points to nothing.</p>
<% } %>
<% if (request.getAttribute("error") != null) { %>
  <p class="bad"><%= Html.esc(request.getAttribute("error")) %></p>
<% } %>
<form method="post" action="/login">
  <label>Username <input name="username" value="alice"></label>
  <label>Password <input name="password" type="password" value="password"></label>
  <button>Log in</button>
</form>
<p>Users: <code>alice/password</code>, <code>bob/password</code>.
   Note the session id in the grey box above, then log in and compare it on the Account page.</p>
</body>
</html>
