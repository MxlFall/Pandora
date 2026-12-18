package com.mxlfall.pandorafixture;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.ComponentName;
import android.net.Uri;
import android.widget.TextView;

public final class OriginActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView label=new TextView(this);
        label.setText("Origem externa");label.setTextSize(24);setContentView(label);
        if(state!=null)return;
        String kind=getIntent().getStringExtra("fixture");
        if(kind==null)kind="image";
        final String id=kind;
        try{FixtureProvider.prepare(this,id);}catch(Exception e){throw new RuntimeException(e);}
        final Uri uri=Uri.parse("content://com.mxlfall.pandorafixture.content/"+id);
        label.post(()->{
            Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,FixtureProvider.mime(id));
            if(id.equals("denied"))view.setComponent(new ComponentName("com.mxlfall.pandora","com.mxlfall.pandora.PandoraExternalOpenActivity"));
            else view.setPackage("com.mxlfall.pandora").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(view);
        });
    }
}
