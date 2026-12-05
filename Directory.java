package com.olproducciones.radio;

import org.json.*;
import java.io.*;
import java.net.*;
import java.text.Normalizer;
import java.util.*;

/** Busca emisoras en radio-browser.info (directorio abierto). Solo MP3 y AAC, sin HLS. Busca la frase y cada palabra suelta, sin acentos. */
public class Directory {
    public static class Hit { public String name, url, label; }
    public static class Result { public List<Hit> hits = new ArrayList<>(); public String note = ""; }

    static final String[] HOSTS = {"all.api.radio-browser.info", "de1.api.radio-browser.info", "nl1.api.radio-browser.info", "at1.api.radio-browser.info"};
    static final Set<String> STOP = new HashSet<>(Arrays.asList("y","e","o","de","del","la","el","los","las","en","fm","am","radio","emisora","stereo","estereo"));

    public static String fold(String t) {
        String d = Normalizer.normalize(t == null ? "" : t, Normalizer.Form.NFD);
        return d.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    static String fetch(String path) throws IOException {
        IOException last = null;
        for (String h : HOSTS) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://" + h + path).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(12000);
                c.setRequestProperty("User-Agent", "OLProducciones/1.13");
                if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                InputStream in = c.getInputStream(); byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 4 * 1024 * 1024) break; }
                in.close(); c.disconnect();
                return bo.toString("UTF-8");
            } catch (IOException e) { last = e; }
        }
        throw last != null ? last : new IOException("sin respuesta");
    }

    static String s(JSONObject o, String k) { String v = o.optString(k, ""); return v == null || v.equals("null") ? "" : v.trim(); }

    static List<Hit> parse(String json, Set<String> seen) throws JSONException {
        List<Hit> list = new ArrayList<>();
        JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String name = s(o, "name"), url = s(o, "url_resolved"); if (url.isEmpty()) url = s(o, "url");
            String codec = s(o, "codec").toUpperCase(Locale.ROOT), country = s(o, "country"), br = s(o, "bitrate");
            if (name.isEmpty() || !(url.startsWith("https://") || url.startsWith("http://"))) continue;
            if (o.optInt("hls", 0) == 1) continue;
            if (!(codec.equals("MP3") || codec.startsWith("AAC"))) continue;
            if (!seen.add(url)) continue;
            Hit h = new Hit();
            h.name = name.replace('|', ' ').trim(); h.url = url;
            h.label = h.name + (country.isEmpty() ? "" : ", " + country) + ", " + codec + (!br.isEmpty() && !br.equals("0") ? " " + br + " kilobits" : "");
            list.add(h);
        }
        return list;
    }

    public static Result search(String q) throws IOException, JSONException {
        String fq = fold(q).trim();
        List<String> words = new ArrayList<>();
        for (String w : fq.split("[ ,.\\-_&+]+")) if (!w.isEmpty()) words.add(w);
        List<String> key = new ArrayList<>();
        for (String w : words) if (w.length() >= 2 && !STOP.contains(w) && !key.contains(w)) key.add(w);
        if (key.isEmpty()) for (String w : words) if (!key.contains(w)) key.add(w);
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        terms.add(fq);
        if (words.size() > 1) { StringBuilder sb = new StringBuilder(); for (String w : words) sb.append(w); terms.add(sb.toString()); }
        for (String w : key) if (w.length() >= 3) terms.add(w);
        Set<String> seen = new HashSet<>(); List<Hit> all = new ArrayList<>(); boolean first = true;
        for (String t : terms) {
            String path = "/json/stations/search?name=" + URLEncoder.encode(t, "UTF-8").replace("+", "%20") + "&limit=200&hidebroken=true&order=clickcount&reverse=true";
            try { all.addAll(parse(fetch(path), seen)); }
            catch (IOException e) { if (first) throw e; }
            first = false;
        }
        int[] sc = new int[all.size()]; int best = 0;
        for (int i = 0; i < all.size(); i++) { String f = fold(all.get(i).name); int n = 0; for (String w : key) if (f.contains(w)) n++; sc[i] = n; if (n > best) best = n; }
        Result r = new Result();
        if (!all.isEmpty() && best >= key.size()) {
            for (int i = 0; i < all.size(); i++) if (sc[i] >= key.size()) r.hits.add(all.get(i));
        } else {
            for (int n = best; n >= 1; n--) for (int i = 0; i < all.size(); i++) if (sc[i] == n) r.hits.add(all.get(i));
            if (!r.hits.isEmpty() && key.size() > 1) r.note = "Ninguna tiene todas las palabras; se muestran las que tienen alguna. ";
        }
        if (r.hits.size() > 150) r.hits = new ArrayList<>(r.hits.subList(0, 150));
        return r;
    }
}
