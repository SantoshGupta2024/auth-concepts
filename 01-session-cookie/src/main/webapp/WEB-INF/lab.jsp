<%@ include file="/WEB-INF/jspf/header.jspf" %>
<h2>Cookie attribute lab</h2>
<p>You are on <code><%= Html.esc(request.getRequestURI()) %></code>.
   Switch between <a href="/lab">/lab</a> and <a href="/lab/echo">/lab/echo</a> to see the effect of <code>Path</code>.</p>

<h3>Cookies the server received on this request</h3>
<table>
  <tr><th>Name</th><th>Value</th></tr>
  <% Cookie[] cookies = request.getCookies();
     if (cookies != null) { for (Cookie c : cookies) { %>
  <tr><td><%= Html.esc(c.getName()) %></td><td><%= Html.esc(c.getValue()) %></td></tr>
  <% } } %>
</table>
<p>The browser only ever sends <code>name=value</code> pairs back. Attributes (HttpOnly, Path, Max-Age...) are instructions
   to the browser and are never sent back to the server - look at them in DevTools &gt; Application &gt; Cookies.</p>

<h3>Cookies JavaScript can see (document.cookie)</h3>
<pre id="js"></pre>
<script>document.getElementById('js').textContent = document.cookie || '(none)';</script>

<h3>Set a test cookie</h3>
<form method="post" action="/lab">
  <p>Name <input name="name" value="demo"> Value <input name="value" value="hello"></p>
  <p>Path <select name="path"><option>/</option><option>/lab/echo</option></select></p>
  <p>Max-Age <input name="maxAge" size="6" placeholder="blank"> seconds
     (blank = session cookie, deleted when the browser closes; 0 = delete now; 60 = persists 60s)</p>
  <p><label><input type="checkbox" name="httpOnly"> HttpOnly</label>
     <label><input type="checkbox" name="secure"> Secure</label>
     SameSite <select name="sameSite"><option value="">(not set)</option><option>Lax</option><option>Strict</option><option>None</option></select></p>
  <button>Set cookie</button>
</form>
</body>
</html>
