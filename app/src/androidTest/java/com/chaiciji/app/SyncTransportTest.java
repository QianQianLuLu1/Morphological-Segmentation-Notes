package com.chaiciji.app;

import android.app.job.JobInfo;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.widget.Switch;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class SyncTransportTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void systemTreesAreIndependentOfTheLocalBackupPicker()throws Exception{
        Intent picker=FolderSync.picker();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE,picker.getAction());
        assertFalse(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
        int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                |Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
        assertEquals(flags,picker.getFlags()&flags);
        Uri selected=DocumentsContract.buildTreeDocumentUri("org.example.documents","library:words");
        assertTrue(SyncDirectory.valid(selected));
        assertFalse(BackupFolder.local(selected));
        assertFalse(SyncDirectory.valid(DocumentsContract.buildDocumentUriUsingTree(selected,"other")));
        assertFalse(SyncDirectory.valid(Uri.parse("file:///library")));
        assertFalse(SyncDirectory.valid(selected.buildUpon().appendQueryParameter("scope","other").build()));
        JobInfo spec=FolderSync.job(context);
        assertTrue(spec.isPeriodic());assertTrue(spec.isPersisted());
        assertEquals(TimeUnit.HOURS.toMillis(6),spec.getIntervalMillis());
        assertNull(spec.getRequiredNetwork());
        assertNotEquals(AutoBackup.job(context).getId(),spec.getId());
        assertEquals(SyncJob.class.getName(),spec.getService().getClassName());
        ServiceInfo info=context.getPackageManager().getServiceInfo(spec.getService(),0);
        assertFalse(info.exported);
        assertEquals("android.permission.BIND_JOB_SERVICE",info.permission);
    }

    @Test public void customScopeIsOnlyADraftUntilAnExplicitConnection(){
        Assume.assumeFalse(FolderSync.status(context).linked());
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->control(a,"我的").performClick());
            await(scene,"数据备份与恢复");
            scene.onActivity(a->control(a,"数据备份与恢复").performClick());
            await(scene,"加密文件夹同步");
            scene.onActivity(a->control(a,"加密文件夹同步").performClick());
            await(scene,"新建同步组");
            scene.onActivity(a->{
                Switch toggle=(Switch)control(a,"同时同步自建词书");
                assertFalse(toggle.isChecked());toggle.performClick();
            });
            scene.recreate();await(scene,"加入同步组");
            scene.onActivity(a->assertTrue(((Switch)control(a,"同时同步自建词书")).isChecked()));
            assertFalse(FolderSync.status(context).linked());
            assertFalse(FolderSync.status(context).custom());
        }
    }
}
