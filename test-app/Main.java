package org.mininsta.fixture;

public class Main extends android.app.Activity {
    public void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        android.widget.TextView label = new android.widget.TextView(this);
        label.setText(Label.value());
        setContentView(label);
    }
}
