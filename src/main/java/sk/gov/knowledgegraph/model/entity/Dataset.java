package sk.gov.knowledgegraph.model.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import sk.gov.knowledgegraph.model.AbstractEntity;

@Data
@EqualsAndHashCode(callSuper = true)
public class Dataset extends AbstractEntity {

    private String publisher;
    private String publisherName;
    private String dataset;
    /** URI stránky, na ktorú vedie odkaz z názvu: séria datasetu, ak ju má, inak dataset. */
    private String datasetPage;
    private String datasetTitle;
    private String catalog;
    private String catalogTitle;
   
    private String datasetType;
    private String datasetTypeLabel;
    
    private String wasDerivedFrom;
    private String wasDerivedFromTitle;
    
    private String theme;
    private String themeLabel;
    private String version;

}
