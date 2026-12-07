package com.mubin.volumebooster

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

object Favs {
    private var cache: ArrayList<Song>? = null

    private fun prefs(c: Context) = c.getSharedPreferences("radio_fav", Context.MODE_PRIVATE)

    fun load(c: Context): List<Song> {
        val cur = cache
        if (cur != null) return cur
        val out = ArrayList<Song>()
        try {
            val a = JSONArray(prefs(c).getString("list", "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    Song(
                        o.getLong("id"),
                        o.getString("name"),
                        o.optString("info", "Live radio"),
                        Uri.parse(o.getString("url"))
                    )
                )
            }
        } catch (e: Exception) {
        }
        cache = out
        return out
    }

    fun isFav(c: Context, id: Long): Boolean = load(c).any { it.id == id }

    fun toggle(c: Context, s: Song): Boolean {
        val l = ArrayList<Song>(load(c))
        val k = l.indexOfFirst { it.id == s.id }
        val now: Boolean
        if (k >= 0) {
            l.removeAt(k)
            now = false
        } else {
            l.add(s)
            now = true
        }
        cache = l
        val a = JSONArray()
        for (x in l) {
            val o = JSONObject()
            o.put("id", x.id)
            o.put("name", x.title)
            o.put("info", x.artist)
            o.put("url", x.uri.toString())
            a.put(o)
        }
        prefs(c).edit().putString("list", a.toString()).apply()
        return now
    }
}

object Playlists {
    private fun prefs(c: Context) = c.getSharedPreferences("playlists", Context.MODE_PRIVATE)

    private fun read(c: Context): JSONObject {
        return try {
            JSONObject(prefs(c).getString("data", "{}") ?: "{}")
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun write(c: Context, o: JSONObject) {
        prefs(c).edit().putString("data", o.toString()).apply()
    }

    fun names(c: Context): List<String> {
        val o = read(c)
        val l = ArrayList<String>()
        val it = o.keys()
        while (it.hasNext()) l.add(it.next())
        l.sort()
        return l
    }

    fun ids(c: Context, name: String): List<Long> {
        val a = read(c).optJSONArray(name) ?: return emptyList()
        val out = ArrayList<Long>()
        for (i in 0 until a.length()) out.add(a.getLong(i))
        return out
    }

    fun create(c: Context, name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val o = read(c)
        if (o.has(n)) return false
        o.put(n, JSONArray())
        write(c, o)
        return true
    }

    fun delete(c: Context, name: String) {
        val o = read(c)
        o.remove(name)
        write(c, o)
    }

    fun add(c: Context, name: String, id: Long): Boolean {
        val o = read(c)
        val a = o.optJSONArray(name) ?: JSONArray()
        for (i in 0 until a.length()) {
            if (a.getLong(i) == id) return false
        }
        a.put(id)
        o.put(name, a)
        write(c, o)
        return true
    }

    fun remove(c: Context, name: String, id: Long) {
        val o = read(c)
        val a = o.optJSONArray(name) ?: return
        val n = JSONArray()
        for (i in 0 until a.length()) {
            if (a.getLong(i) != id) n.put(a.getLong(i))
        }
        o.put(name, n)
        write(c, o)
    }
}

object Hidden {
    private var cache: HashSet<Long>? = null

    private fun prefs(c: Context) = c.getSharedPreferences("radio_hidden", Context.MODE_PRIVATE)

    private fun ids(c: Context): HashSet<Long> {
        val cur = cache
        if (cur != null) return cur
        val set = HashSet<Long>()
        val saved = prefs(c).getStringSet("ids", emptySet()) ?: emptySet()
        for (x in saved) {
            val v = x.toLongOrNull()
            if (v != null) set.add(v)
        }
        cache = set
        return set
    }

    private fun save(c: Context, set: HashSet<Long>) {
        val out = HashSet<String>()
        for (x in set) out.add(x.toString())
        prefs(c).edit().putStringSet("ids", out).apply()
    }

    fun has(c: Context, id: Long): Boolean = ids(c).contains(id)

    fun count(c: Context): Int = ids(c).size

    fun hide(c: Context, id: Long) {
        val set = ids(c)
        set.add(id)
        save(c, set)
    }

    fun clear(c: Context) {
        val set = ids(c)
        set.clear()
        save(c, set)
    }
}
