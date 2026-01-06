package com.example.cpre388proj2;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.cpre388proj2.FileSync.NoteRepository;
import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.FlashcardsNote;
import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.notes.NoteType;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

/** Quiz-only activity for flashcards note. */
public class FlashcardsQuizActivity extends AppCompatActivity {

    private NoteRepository repo;
    private FlashcardsNote deck;
    private TextView titleText;
    private TextView questionText;
    private RadioGroup optionsGroup;
    private Button nextButton;
    private TextView scoreText;

    private int currentIndex = 0;
    private int correctCount = 0;
    private final List<Integer> incorrectIndices = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_flashcards_quiz);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) { Toast.makeText(this, "Please sign in first", Toast.LENGTH_SHORT).show(); finish(); return; }

        repo = new NoteRepository(getApplicationContext());

        titleText = findViewById(R.id.quiz_title_text);
        questionText = findViewById(R.id.quiz_question_text);
        optionsGroup = findViewById(R.id.quiz_options_group);
        nextButton = findViewById(R.id.quiz_next_button);
        scoreText = findViewById(R.id.quiz_score_text);

        String noteId = getIntent().getStringExtra("noteId");
        if (noteId == null || noteId.isEmpty()) { Toast.makeText(this, "Missing flashcards id", Toast.LENGTH_LONG).show(); finish(); return; }

        repo.loadLocalNote(noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note n) {
                runOnUiThread(() -> {
                    if (n.getType() != NoteType.FLASHCARDS) { Toast.makeText(FlashcardsQuizActivity.this, "Not flashcards", Toast.LENGTH_LONG).show(); finish(); return; }
                    deck = (FlashcardsNote) n;
                    titleText.setText(deck.getTitle() != null ? deck.getTitle() : getString(R.string.flashcards_quiz_title));
                    if (deck.getCards() == null || deck.getCards().isEmpty()) {
                        questionText.setText(R.string.flashcards_empty);
                        nextButton.setEnabled(false);
                        return;
                    }
                    showCard(0);
                });
            }
            @Override public void onError(Exception e) { runOnUiThread(() -> { Toast.makeText(FlashcardsQuizActivity.this, e.getMessage(), Toast.LENGTH_LONG).show(); finish(); }); }
        });

        nextButton.setOnClickListener(v -> onNext());
    }

    private void showCard(int idx) {
        currentIndex = idx;
        var cards = deck.getCards();
        if (idx >= cards.size()) { finishQuiz(); return; }
        var card = cards.get(idx);
        questionText.setText(card.question);
        optionsGroup.removeAllViews();

        // Build shuffled order of option indices
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < card.options.size(); i++) order.add(i);
        Collections.shuffle(order);

        // Disable Next until an option is chosen
        nextButton.setEnabled(false);

        for (int pos = 0; pos < order.size(); pos++) {
            int originalIdx = order.get(pos);
            RadioButton rb = new RadioButton(this);
            rb.setText(card.options.get(originalIdx));
            rb.setId(View.generateViewId());
            int finalOriginalIdx = originalIdx;
            rb.setOnClickListener(v -> handleSelection(finalOriginalIdx));
            optionsGroup.addView(rb);
        }
        updateScoreText();
        nextButton.setText(idx == cards.size() - 1 ? R.string.flashcards_finish : R.string.flashcards_next);
    }

    private void handleSelection(int selectedIdx) {
        var card = deck.getCards().get(currentIndex);
        boolean isCorrect = selectedIdx == card.correctIndex;
        if (isCorrect) {
            Toast.makeText(this, R.string.flashcards_correct, Toast.LENGTH_SHORT).show();
            correctCount++;
        } else {
            Toast.makeText(this, R.string.flashcards_incorrect, Toast.LENGTH_SHORT).show();
            incorrectIndices.add(currentIndex);
            // Highlight the correct answer
            highlightCorrectOption(card.correctIndex);
        }
        // Disable further selection for this card and enable Next
        for (int i = 0; i < optionsGroup.getChildCount(); i++) optionsGroup.getChildAt(i).setEnabled(false);
        nextButton.setEnabled(true);
    }

    private void highlightCorrectOption(int correctIndex) {
        // Find the RadioButton with text matching the correct option and highlight it.
        String correctText = deck.getCards().get(currentIndex).options.get(correctIndex);
        for (int i = 0; i < optionsGroup.getChildCount(); i++) {
            View child = optionsGroup.getChildAt(i);
            if (child instanceof RadioButton) {
                RadioButton rb = (RadioButton) child;
                if (String.valueOf(rb.getText()).equals(correctText)) {
                    rb.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
                    rb.setChecked(true);
                }
            }
        }
    }

    private void onNext() {
        showCard(currentIndex + 1);
    }

    private void finishQuiz() {
        updateScoreText();
        // Show final score
        int total = deck.getCards().size();
        questionText.setText(getString(R.string.flashcards_score, correctCount, total));
        optionsGroup.removeAllViews();

        // Show review of incorrect answers
        if (!incorrectIndices.isEmpty()) {
            TextView header = new TextView(this);
            header.setText(getString(R.string.flashcards_review_header));
            header.setTypeface(null, android.graphics.Typeface.BOLD);
            optionsGroup.addView(header);
            for (int idx : incorrectIndices) {
                FlashcardsNote.Flashcard c = deck.getCards().get(idx);
                TextView item = new TextView(this);
                item.setText(getString(R.string.flashcards_review_item, c.question, c.options.get(c.correctIndex)));
                optionsGroup.addView(item);
            }
        } else {
            TextView allCorrect = new TextView(this);
            allCorrect.setText(getString(R.string.flashcards_all_correct));
            optionsGroup.addView(allCorrect);
        }

        // Finish button exits
        nextButton.setText(R.string.flashcards_finish);
        nextButton.setEnabled(true);
        nextButton.setOnClickListener(v -> {
            Intent intent = new Intent(FlashcardsQuizActivity.this, FolderBrowserActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        });
    }

    private void updateScoreText() {
        List<FlashcardsNote.Flashcard> cards = deck.getCards();
        scoreText.setText(getString(R.string.flashcards_score, correctCount, cards.size()));
    }
}
