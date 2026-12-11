package com.example.text.stats;

/** Count, sum and average of word counts over a set of text events (all time, or a time window). */
public record EventAggregate(long texts, long words, double averageWordsPerText) {
}
