package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A text, a video or an audio, kept once however many exercises rest on it. */
@Entity
@Table(schema = "core", name = "support_material")
public class SupportMaterial extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parsing_run_id", nullable = false)
    private ParsingRun parsingRun;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SupportKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SupportOrigin origin;

    private String title;

    @Column(name = "content_text")
    private String contentText;

    private String address;

    @Column(name = "source_page")
    private Integer sourcePage;

    protected SupportMaterial() {}

    /** Creates a text found in the document. The title may be null. */
    public static SupportMaterial text(ParsingRun parsingRun, String title, String contentText, int sourcePage) {
        SupportMaterial text = new SupportMaterial(parsingRun, SupportKind.TEXT, SupportOrigin.DOCUMENT, title);
        text.contentText = contentText;
        text.sourcePage = sourcePage;
        return text;
    }

    /** Creates a link found in the document. The kind is a video or an audio, and the title may be null. */
    public static SupportMaterial link(
            ParsingRun parsingRun, SupportKind kind, String title, String address, int sourcePage) {
        SupportMaterial link = new SupportMaterial(parsingRun, kind, SupportOrigin.DOCUMENT, title);
        link.address = address;
        link.sourcePage = sourcePage;
        return link;
    }

    /** Creates a mark that an instruction names a supporting material and parsing did not find it. */
    public static SupportMaterial missing(ParsingRun parsingRun, SupportKind kind, String title) {
        return new SupportMaterial(parsingRun, kind, SupportOrigin.MISSING, title);
    }

    private SupportMaterial(ParsingRun parsingRun, SupportKind kind, SupportOrigin origin, String title) {
        this.parsingRun = parsingRun;
        this.kind = kind;
        this.origin = origin;
        this.title = title;
    }

    public ParsingRun getParsingRun() {
        return parsingRun;
    }

    public SupportKind getKind() {
        return kind;
    }

    public SupportOrigin getOrigin() {
        return origin;
    }

    public String getTitle() {
        return title;
    }

    public String getContentText() {
        return contentText;
    }

    public String getAddress() {
        return address;
    }

    public Integer getSourcePage() {
        return sourcePage;
    }
}
