<%@ include file="/WEB-INF/jspf/header.jspf" %>
<h2>Login</h2>
<% if (request.getAttribute("error") != null) { %>
  <p class="bad"><%= Html.esc(request.getAttribute("error")) %></p>
<% } %>
<form method="post" action="/login">
  <label>Username <input name="username" value="alice"></label>
  <label>Password <input name="password" type="password" value="password"></label>
  <button>Log in</button>
</form>
<p>Users: <code>alice/password</code> (victim), <code>bob/password</code>. Mallory is the attacker and has no login.</p>
<p>Tip: log in again after changing the defence mode in Chrome/Edge - see the README section on Chrome's "Lax by default" and the 2-minute rule.</p>
</body>
</html>
