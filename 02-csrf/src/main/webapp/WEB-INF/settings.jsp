<%@ include file="/WEB-INF/jspf/header.jspf" %>
<h2>Defence mode</h2>
<% if (request.getParameter("saved") != null) { %>
  <p class="ok">Saved. If you were logged in, your session id was rotated so the browser just received a new
     JSESSIONID Set-Cookie with the new attributes (check DevTools &gt; Network &gt; the /settings response).</p>
<% } %>
<% if (request.getParameter("reset") != null) { %><p class="ok">Balances, emails and log reset.</p><% } %>
<form method="post" action="/settings">
  <table>
    <tr><th></th><th>Mode</th><th>Session cookie</th><th>Token</th><th>Origin check</th><th>What it does</th></tr>
    <% for (DefenceMode m : DefenceMode.values()) { %>
    <tr>
      <td><input type="radio" name="mode" value="<%= m %>" <%= m == currentMode ? "checked" : "" %>></td>
      <td><b><%= m %></b></td>
      <td><%= BankSettings.cookieAttributesFor(m) %></td>
      <td><%= m.isTokenCheck() ? "yes" : "-" %></td>
      <td><%= m.isOriginCheck() ? "yes" : "-" %></td>
      <td><%= Html.esc(m.getDescription()) %></td>
    </tr>
    <% } %>
  </table>
  <p><label><input type="checkbox" name="baseline" <%= BankSettings.isBaselineNoneSecure() ? "checked" : "" %>>
     Baseline cookie <b>SameSite=None; Secure</b> for the modes that do not set SameSite themselves
     (NONE, SYNCHRONIZER_TOKEN, ORIGIN_CHECK, TOKEN_AND_ORIGIN).</label><br>
     Unchecked = no SameSite attribute, like most legacy apps; Chrome/Edge then apply "Lax by default".
     Checked = the browser always sends the cookie cross-site, so you can see the token / Origin check doing the blocking.</p>
  <p><button>Apply mode</button></p>
</form>
<form method="post" action="/settings">
  <button name="action" value="reset">Reset balances, emails and log</button>
</form>
<p>This page is deliberately public and exempt from the CSRF filter so you can never lock yourself out of the lab.
   In a real app, admin settings are exactly what an attacker would target - protect them.</p>
<p>Attacker site: <a href="http://127.0.0.1:8092/">http://127.0.0.1:8092/</a> (cross-site) &nbsp;|&nbsp;
   <a href="http://localhost:8092/">http://localhost:8092/</a> (same-site, different port)</p>
<%@ include file="/WEB-INF/jspf/events.jspf" %>
</body>
</html>
