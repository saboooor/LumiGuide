package ca.saboor.lumiguide;

import java.util.*;
import java.net.URI;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;

final class Handbook {
    record Page(String path, String title, String description, String keywords, String markdown, String icon, List<ExtraButton> extra_buttons,
                String date_created, String last_updated) {
        Page(String path, String title, String description, String keywords, String markdown, String icon, List<ExtraButton> extra_buttons) {
            this(path, title, description, keywords, markdown, icon, extra_buttons, null, null);
        }
        net.kyori.adventure.key.Key sprite() { return ButtonIcon.guideSprite(icon); }
        net.kyori.adventure.text.Component content() { return Markdown.render(markdown); }
    }
    record ExtraButton(String label, String href, String icon) {}
    record GuideButton(String label, Page target, net.kyori.adventure.key.Key icon) {}
    record Menu(String text, String href, List<Menu> items) {}
    record Feed(int version, String root, List<Menu> menu, List<Page> pages) {
        Feed(int version, List<Menu> menu, List<Page> pages) { this(version, null, menu, pages); }
        String rootPath() {
            if (root != null) return URI.create(root).getRawPath();
            // Older version 1 feeds did not declare a root. Infer it from their paths.
            if (pages == null || pages.isEmpty() || pages.getFirst() == null || pages.getFirst().path == null)
                throw new IllegalArgumentException("Missing handbook root");
            String path = pages.getFirst().path;
            int slash = path.indexOf('/', 1);
            if (slash < 0) throw new IllegalArgumentException("Invalid handbook root");
            return path.substring(0, slash + 1);
        }
        boolean validPath(String path) {
            return path != null && path.matches("/(?:[a-z0-9_-]+/)*") && path.startsWith(rootPath());
        }
        String guidePath(String query) {
            String path = query.startsWith("/") ? query : rootPath() + query;
            if (!path.endsWith("/")) path += "/";
            return validPath(path) ? path : null;
        }
        String website(String source) {
            return root != null ? root : URI.create(source).resolve(rootPath()).toString();
        }
        String linkPath(String destination, String sourcePath) {
            try {
                URI home = URI.create(root != null ? root : "https://handbook.invalid" + rootPath());
                URI target = home.resolve(sourcePath).resolve(destination);
                if (!Objects.equals(home.getScheme(), target.getScheme()) || !Objects.equals(home.getRawAuthority(), target.getRawAuthority())) return null;
                String path = target.getRawPath();
                if (!path.endsWith("/")) path += "/";
                return validPath(path) ? path : null;
            } catch (IllegalArgumentException e) { return null; }
        }
        Feed checked() {
            if (version != 1 || menu == null || pages == null || pages.isEmpty() || pages.size() > 2000)
                throw new IllegalArgumentException("Invalid handbook feed");
            if (root != null) {
                URI uri = URI.create(root);
                if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                        || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                        || !uri.getRawPath().matches("/(?:[a-z0-9_-]+/)*"))
                    throw new IllegalArgumentException("Invalid handbook root");
            }
            if (!rootPath().matches("/(?:[a-z0-9_-]+/)*")) throw new IllegalArgumentException("Invalid handbook root");
            Set<String> paths = new HashSet<>();
            for (Page p : pages) {
                if (p == null || p.path == null || !validPath(p.path) || !paths.add(p.path)
                        || p.title == null || p.title.isBlank() || p.markdown == null || p.markdown.length() > 500000)
                    throw new IllegalArgumentException("Invalid handbook page");
            }
            for (Page p : pages) if (p.extra_buttons != null) {
                if (p.extra_buttons.size() > 100) throw new IllegalArgumentException("Too many extra buttons");
                for (ExtraButton button : p.extra_buttons) {
                    if (button == null || button.label == null || button.label.isBlank() || button.label.length() > 100
                            || button.href == null || !validPath(button.href))
                        throw new IllegalArgumentException("Invalid extra guide button");
                }
            }
            return this;
        }
        Page page(String path) { return pages.stream().filter(p -> p.path.equals(path)).findFirst().orElse(null); }
        List<GuideButton> buttons(Page source) {
            if (source == null) return List.of();
            List<GuideButton> buttons = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            if (source.extra_buttons != null) for (ExtraButton extra : source.extra_buttons) {
                Page target = page(extra.href);
                if (target != null && !target.path.equals(source.path) && seen.add(target.path))
                    buttons.add(new GuideButton(extra.label, target, extra.icon == null ? target.sprite() : ButtonIcon.guideSprite(extra.icon)));
            }
            for (String path : links(source.markdown, destination -> linkPath(destination, source.path))) {
                Page target = page(path);
                if (target != null && !target.path.equals(source.path) && seen.add(target.path))
                    buttons.add(new GuideButton(target.title, target, target.sprite()));
            }
            return List.copyOf(buttons);
        }
        List<Page> search(String query) {
            String[] terms = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
            return pages.stream().filter(p -> Arrays.stream(terms).allMatch(t ->
                (p.title + " " + Objects.toString(p.description, "") + " " + Objects.toString(p.keywords, "") + " " + p.path)
                .toLowerCase(Locale.ROOT).contains(t))).sorted(Comparator.comparing(Page::title)).toList();
        }
    }
    static String render(String markdown) {
        return Markdown.plain(markdown);
    }
    static List<String> links(String markdown) {
        return links(markdown, destination -> {
            String path = destination.split("[?#]", 2)[0];
            if (!path.startsWith("/") || path.startsWith("//")) return null;
            return path.endsWith("/") ? path : path + "/";
        });
    }
    static List<String> links(String markdown, java.util.function.Function<String, String> resolve) {
        Set<String> paths = new LinkedHashSet<>();
        Parser.builder().build().parse(markdown).accept(new AbstractVisitor() {
            public void visit(Link n) {
                String path = resolve.apply(n.getDestination());
                if (path != null) paths.add(path);
                visitChildren(n);
            }
        });
        return List.copyOf(paths);
    }
}
