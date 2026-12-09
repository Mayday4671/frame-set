package com.mayday.frameset.ainiang;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** AI 娘化专题角色档案实体（映射 {@code tbl_ai_niang_character}） */
@TableName("tbl_ai_niang_character")
public class AiNiangCharacterEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String slug;
    private String name;
    private String tagline;
    private String modelName;
    private String modelVendor;
    private String aliasesJson;
    private String intro;
    private String note;
    private String appearanceFeaturesJson;
    private String creator;
    private String creatorLicense;
    private String profileUrl;
    private String originLinksJson;
    private Long refItemId;
    private Integer sortOrder;
    private Boolean published;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTagline() { return tagline; }
    public void setTagline(String tagline) { this.tagline = tagline; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public String getModelVendor() { return modelVendor; }
    public void setModelVendor(String modelVendor) { this.modelVendor = modelVendor; }
    public String getAliasesJson() { return aliasesJson; }
    public void setAliasesJson(String aliasesJson) { this.aliasesJson = aliasesJson; }
    public String getIntro() { return intro; }
    public void setIntro(String intro) { this.intro = intro; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getAppearanceFeaturesJson() { return appearanceFeaturesJson; }
    public void setAppearanceFeaturesJson(String appearanceFeaturesJson) { this.appearanceFeaturesJson = appearanceFeaturesJson; }
    public String getCreator() { return creator; }
    public void setCreator(String creator) { this.creator = creator; }
    public String getCreatorLicense() { return creatorLicense; }
    public void setCreatorLicense(String creatorLicense) { this.creatorLicense = creatorLicense; }
    public String getProfileUrl() { return profileUrl; }
    public void setProfileUrl(String profileUrl) { this.profileUrl = profileUrl; }
    public String getOriginLinksJson() { return originLinksJson; }
    public void setOriginLinksJson(String originLinksJson) { this.originLinksJson = originLinksJson; }
    public Long getRefItemId() { return refItemId; }
    public void setRefItemId(Long refItemId) { this.refItemId = refItemId; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public Boolean getPublished() { return published; }
    public void setPublished(Boolean published) { this.published = published; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
