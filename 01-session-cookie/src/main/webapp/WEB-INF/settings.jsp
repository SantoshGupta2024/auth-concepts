<%@ include file="/WEB-INF/jspf/header.jspf" %>
<h2>Lab settings</h2>
<% if (request.getParameter("saved") != null) { %>
  <p class="ok">Saved. New values apply to the <b>next</b> Set-Cookie of JSESSIONID (a new session, or a login with fixation protection on).
     Easiest: click Logout, then log in again.</p>
<% } %>
<form method="post" action="/settings">
  <p><label><input type="checkbox" name="httpOnly" <%= LabSettings.isHttpOnly() ? "checked" : "" %>>
     HttpOnly on JSESSIONID (JavaScript cannot read the cookie)</label></p>
  <p><label><input type="checkbox" name="fixation" <%= LabSettings.fixationProtection ? "checked" : "" %>>
     Session fixation protection (call <code>request.changeSessionId()</code> on login)</label></p>
  <p>SameSite on JSESSIONID:
    <select name="sameSite">
      <% for (String v : new String[] {"unset", "lax", "strict", "none"}) { %>
        <option value="<%= v %>" <%= v.equalsIgnoreCase(LabSettings.getSameSite()) ? "selected" : "" %>><%= v %></option>
      <% } %>
    </select> (unset = attribute not sent)</p>
  <p>Idle timeout applied at login: <input name="timeout" size="5" value="<%= LabSettings.timeoutSeconds %>"> seconds</p>
  <button>Save</button>
</form>
<p>Secure flag is a startup flag only (<code>-Dsecure=true</code>) because the servlet spec only lets you change
   <code>SessionCookieConfig</code> while the app is starting.</p>
</body>
</html>
