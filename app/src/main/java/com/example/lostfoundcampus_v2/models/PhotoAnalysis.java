package com.example.lostfoundcampus_v2.models;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/** Analyse IA enregistrée pour une photo (table Supabase « photo_analyses »). */
public class PhotoAnalysis {

    @SerializedName("photo_index")
    public int photoIndex;
    public List<String> labels;
    @SerializedName("label_confidence")
    public Integer labelConfidence;
    @SerializedName("detected_texts")
    public List<String> detectedTexts;
    @SerializedName("dominant_color")
    public String dominantColor;
}
