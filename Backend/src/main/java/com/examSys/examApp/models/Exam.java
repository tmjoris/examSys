package com.examSys.examApp.models;

import jakarta.persistence.*;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

@Entity
public class Exam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    private String course;
    private String examName;

    // Time limit for the whole exam; null means one minute per question.
    private Integer durationMinutes;

    // If set, each attempt shows this many questions drawn at random from the exam's questions.
    private Integer questionsPerAttempt;

    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL)
    
    @JsonIgnore
    private List<Question> questions;

    // Getters and setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCourse() {
        return course;
    }

    public void setCourse(String course) {
        this.course = course;
    }

    public String getExamName() {
        return examName;
    }

    public void setExamName(String examName) {
        this.examName = examName;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    public Integer getQuestionsPerAttempt() {
        return questionsPerAttempt;
    }

    public void setQuestionsPerAttempt(Integer questionsPerAttempt) {
        this.questionsPerAttempt = questionsPerAttempt;
    }

    // Lets the exam list show how many questions an exam has without sending them.
    @JsonProperty(value = "questionCount", access = JsonProperty.Access.READ_ONLY)
    public int getQuestionCount() {
        return questions == null ? 0 : questions.size();
    }

    public List<Question> getQuestions() {
        return questions;
    }

    public void setQuestions(List<Question> questions) {
        this.questions = questions;
    }
}
