<%@ include file="/WEB-INF/jspf/header.jspf" %>
<%
    String before = (String) session.getAttribute("idBeforeLogin");
    boolean changed = before != null && !before.equals(session.getId());
%>
<h2>Account page (protected by AuthFilter)</h2>
<p>Welcome, <b><%= Html.esc(session.getAttribute("user")) %></b>. You can only see this page because the session
   found via your JSESSIONID cookie has a <code>user</code> attribute.</p>
<table>
  <tr><th>Session id before login</th><td><code><%= Html.esc(before) %></code></td></tr>
  <tr><th>Session id now</th><td><code><%= session.getId() %></code></td></tr>
  <tr><th>Changed on login?</th>
      <td><% if (changed) { %><span class="ok">YES - session fixation protection worked</span>
          <% } else { %><span class="bad">NO - same id as before login: vulnerable to session fixation</span><% } %></td></tr>
  <tr><th>Idle timeout</th><td><%= session.getMaxInactiveInterval() %> seconds</td></tr>
  <tr><th>Created</th><td><%= new Date(session.getCreationTime()) %></td></tr>
</table>
<p>Wait longer than the idle timeout without clicking anything, then reload: you are sent to the login page with an "expired" message.</p>
</body>
</html>
