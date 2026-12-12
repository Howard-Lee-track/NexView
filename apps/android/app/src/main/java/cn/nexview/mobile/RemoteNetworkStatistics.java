package cn.nexview.mobile;

import org.json.JSONObject;
import java.util.Locale;

/** Monotonic, thread-safe measurements; the UI samples these once a second, as on iOS. */
final class RemoteNetworkStatistics {
    static final class Traffic {
        final long inbound,outbound;final double loss;
        Traffic(JSONObject json){inbound=json.optLong("inbound",-1);outbound=json.optLong("outbound",-1);loss=json.optDouble("loss",Double.NaN);}
    }
    static final class Report {
        final Traffic[] traffic=new Traffic[4];final int mode;final boolean srtp;final double rtt;
        final String decoder,localEndpoint,remoteEndpoint;
        final long decodedFrames;
        Report(JSONObject json){
            String[] keys={"video","audio","data","total"};
            for(int i=0;i<keys.length;i++){JSONObject item=json.optJSONObject(keys[i]);traffic[i]=item==null?null:new Traffic(item);}
            mode=json.optInt("mode",2);srtp=json.optBoolean("srtp");rtt=json.optDouble("rtt",Double.NaN);
            decodedFrames=json.optLong("decodedFrames",-1);
            decoder=json.optString("decoder","");
            localEndpoint=json.optString("localEndpoint","");
            remoteEndpoint=json.optString("remoteEndpoint","");
        }
    }
    static final class Snapshot {
        final Report report;final int fps,width,height;final double latency,rtt;
        final String remoteEncoder,localDecoder;
        Snapshot(Report report,int fps,int width,int height,double latency,double rtt,String remoteEncoder,String localDecoder){this.report=report;this.fps=fps;this.width=width;this.height=height;this.latency=latency;this.rtt=rtt;this.remoteEncoder=remoteEncoder;this.localDecoder=localDecoder;}
        int decodedFps = -1;
        String decodeRate() { return decodedFps < 0 ? "—" : Integer.toString(decodedFps); }
        String mode(){return report==null?"—":report.mode==0?L10n.tr("P2P 直连"):report.mode==1?L10n.tr("TURN 中继"):"—";}
        String resolution(){return width>0&&height>0?width+" × "+height:"—";}
    }
    private int decodedFps = -1;
    private final double[] timestamps = new double[240];
    private final double[] delays = new double[240];
    private int head, size;
    private Report report;
    private String remoteEncoder="";
    private double reportTime,rttTime,averageRtt=Double.NaN;
    private long lastFrameId;
    private int width,height;

    static double now(){return System.nanoTime()/1_000_000_000.0;}
    synchronized void receiveRemoteEncoder(String encoder){remoteEncoder=encoder;}
    synchronized void receive(Report value,double now){
        double interval = now - reportTime;
        decodedFps = report != null && report.decodedFrames >= 0 && value.decodedFrames >= report.decodedFrames
                && interval > 0 && interval < 3
                ? (int)Math.round((value.decodedFrames - report.decodedFrames) / interval) : -1;
        report=value;reportTime=now;
        if(!Double.isFinite(value.rtt)||value.rtt<0||value.rtt>2000)return;
        averageRtt=Double.isFinite(averageRtt)&&now-rttTime<3?averageRtt+.25*(value.rtt-averageRtt):value.rtt;rttTime=now;
    }
    synchronized void frame(long id,double latency,int width,int height,double now){
        if(id<=lastFrameId||width<=0||height<=0)return;lastFrameId=id;this.width=width;this.height=height;
        // Native code validates clock calibration before adding local decode/render waits.
        // A valid but slow frame must not disappear just because its delay exceeds 5 s.
        prune(now);
        if (size == timestamps.length) removeFirst();
        int i = (head + size++) % timestamps.length;
        timestamps[i] = now;
        delays[i] = Double.isFinite(latency) && latency >= 0 ? latency : Double.NaN;
    }
    synchronized void resetVideo(){size=head=width=height=0;decodedFps=-1;}
    synchronized Snapshot snapshot(double now){
        prune(now);double total=0;int count=0;
        for (int i = 0; i < size; i++) {
            double delay = delays[(head + i) % delays.length];
            if (Double.isFinite(delay)) { total += delay; count++; }
        }
        Snapshot snapshot = new Snapshot(now-reportTime<3?report:null,size,width,height,count==0?Double.NaN:total/count,now-rttTime<3?averageRtt:Double.NaN,remoteEncoder,report==null?"":report.decoder);
        if (snapshot.report != null) snapshot.decodedFps = decodedFps;
        return snapshot;
    }
    private void removeFirst() {
        head = (head + 1) % timestamps.length;
        size--;
    }
    private void prune(double now) {
        while (size > 0 && now - timestamps[head] >= 1) removeFirst();
    }
    static String bitrate(long value){return value<0?"—":value>=1_000_000?String.format(Locale.ROOT,"%.1f Mbps",value/1_000_000.0):value>=1000?String.format(Locale.ROOT,"%.0f Kbps",value/1000.0):value+" bps";}
    static String loss(double value){return Double.isFinite(value)&&value>=0?String.format(Locale.ROOT,"%.1f%%",value*100):"—";}
    static String latency(double value){return !Double.isFinite(value)||value<0?"—":value<1?"<1 ms":String.format(Locale.ROOT,"%.0f ms",value);}
}
