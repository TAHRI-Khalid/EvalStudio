package tk.tahri.eval.desktop.model;

import java.time.Instant;

public class Group {

    private String id;

    private String name;
    private String etablissement;
    private String section;
    private String year;
    private String logoUrl;
    private String theme;
    private Instant createdAt = Instant.now();

    public Group() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEtablissement() {
        return etablissement;
    }

    public void setEtablissement(String etablissement) {
        this.etablissement = etablissement;
    }

    public String getSection() {
        return section;
    }

    public void setSection(String section) {
        this.section = section;
    }

    public String getYear() {
        return year;
    }

    public void setYear(String year) {
        this.year = year;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public String getTheme() {
        return theme;
    }

    public void setTheme(String theme) {
        this.theme = theme;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    // Record-style accessors
    public String name() { return name; }
    public String etablissement() { return etablissement; }
    public String section() { return section; }
    public String year() { return year; }
    public String logoUrl() { return logoUrl; }

    @Override
    public String toString() {
        return name != null ? name : "Sans nom";
    }
}
