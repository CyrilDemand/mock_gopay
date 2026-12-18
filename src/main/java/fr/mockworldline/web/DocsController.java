package fr.mockworldline.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

/** Documentation : rendu des fichiers Markdown de src/main/resources/docs (mêmes fichiers que sur le dépôt). */
@Controller
public class DocsController {

    public record DocPage(String slug, String title, String file) {
    }

    private static final Pattern FILE = Pattern.compile("(\\d+)-([a-z0-9-]+)\\.md");
    private static final Pattern MD_LINK = Pattern.compile("href=\"(?:\\./)?\\d+-([a-z0-9-]+)\\.md(#[^\"]*)?\"");

    private final List<DocPage> pages = new ArrayList<>();
    private final Map<String, String> html = new ConcurrentHashMap<>();
    private final Parser parser;
    private final HtmlRenderer renderer;

    public DocsController() throws IOException {
        List<Extension> ext = List.of(TablesExtension.create(), HeadingAnchorExtension.create());
        parser = Parser.builder().extensions(ext).build();
        renderer = HtmlRenderer.builder().extensions(ext).build();
        Resource[] resources;
        try {
            resources = new PathMatchingResourcePatternResolver().getResources("classpath*:docs/*.md");
        } catch (IOException e) {
            resources = new Resource[0];
        }
        Arrays.sort(resources, Comparator.comparing(Resource::getFilename));
        for (Resource r : resources) {
            Matcher m = FILE.matcher(r.getFilename());
            if (!m.matches()) {
                continue;
            }
            String text = read(r);
            String title = text.lines().filter(l -> l.startsWith("# ")).findFirst().map(l -> l.substring(2).trim()).orElse(m.group(2));
            pages.add(new DocPage(m.group(2), title, r.getFilename()));
            html.put(m.group(2), render(text));
        }
    }

    @GetMapping("/docs")
    public String index(Model model) {
        return page(pages.isEmpty() ? "" : pages.getFirst().slug(), model);
    }

    @GetMapping("/docs/{slug}")
    public String page(@PathVariable String slug, Model model) {
        DocPage page = pages.stream().filter(p -> p.slug().equals(slug)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Page de documentation introuvable"));
        model.addAttribute("pages", pages);
        model.addAttribute("page", page);
        model.addAttribute("content", html.get(slug));
        int i = pages.indexOf(page);
        model.addAttribute("previous", i > 0 ? pages.get(i - 1) : null);
        model.addAttribute("next", i < pages.size() - 1 ? pages.get(i + 1) : null);
        return "docs";
    }

    private String render(String markdown) {
        String out = renderer.render(parser.parse(markdown));
        out = MD_LINK.matcher(out).replaceAll(mr -> "href=\"/docs/" + mr.group(1) + (mr.group(2) == null ? "" : mr.group(2)) + "\"");
        out = out.replace("<table>", "<div class=\"fr-table fr-table--no-caption\"><div class=\"fr-table__wrapper\"><div class=\"fr-table__container\"><div class=\"fr-table__content\"><table>")
                .replace("</table>", "</table></div></div></div></div>");
        out = out.replace("<blockquote>", "<div class=\"fr-callout\">").replace("</blockquote>", "</div>");
        return out;
    }

    private static String read(Resource r) throws IOException {
        try (InputStream in = r.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
