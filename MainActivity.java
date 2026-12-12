package com.b24.shobito;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(ShobitoOverlayPlugin.class);
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onResume() {
        super.onResume();
        OverlayService.setAppVisible(true);
    }

    @Override
    public void onPause() {
        super.onPause();
        OverlayService.setAppVisible(false);
    }
}
