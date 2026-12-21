"""Evaluate captured animation windows using app-linked SurfaceFlinger display frames.
Requires the perfetto Python package on the analysis computer, never on the phone.
Usage: python tools/analyze_frames.py [--reveal] path/to/sample.trace ...
"""
import argparse, json, os, sys, math, csv
from pathlib import Path
from perfetto.trace_processor import TraceProcessor, TraceProcessorConfig
# Times are CLOCK_BOOTTIME seconds from adb. Each fixed-length window excludes
# deliberate reading time and includes any stall between the gesture and the turn.
WINDOWS={'tear1':2.0,'tear5':2.0,'flip2':1.0,'flip3':1.0,'flip4':1.0,'flip5':1.0}
SCROLL_WINDOWS={'scroll1':1.0,'scroll2':1.0,'scroll3':1.0}
# record_frames.py swipes for 740 / 810 ms. Include the final 100 ms of
# each gesture and 700 ms for the pouch to clear, including its fade.
REVEAL_OFFSETS_MS={'tear1':640,'tear5':710}
query="""
SELECT d.display_frame_token token, MAX(d.ts+d.dur) AS present
FROM actual_frame_timeline_slice a
JOIN actual_frame_timeline_slice d ON a.display_frame_token=d.display_frame_token
WHERE a.layer_name LIKE '%com.chaiciji.app/%MainActivity%' AND d.layer_name IS NULL
AND a.present_type != 'Dropped Frame' AND d.present_type != 'Dropped Frame'
AND a.dur>=0 AND d.dur>=0
GROUP BY d.display_frame_token
ORDER BY present
"""
def analyze(trace,reveal=False):
    marks=json.loads(trace.with_suffix('.json').read_text())
    windows=SCROLL_WINDOWS if marks.get('scenario')=='album' else WINDOWS
    if marks.get('scenario')=='interactions':
        windows=marks['windows']
    if reveal:
        windows={label:0.8 for label in REVEAL_OFFSETS_MS if label in marks}
        if not windows:raise ValueError('--reveal needs a trace with tear1 or tear5')
    layer="com.chaiciji.app.debug/" if marks.get('variant')=='debug' else "com.chaiciji.app/"
    # Set a local binary explicitly to run in an entirely offline environment.
    config=TraceProcessorConfig(bin_path=os.getenv("CHAICIJI_TRACE_PROCESSOR"))
    with TraceProcessor(trace=str(trace),config=config) as tp:
        frames=[x.present for x in tp.query(query.replace("com.chaiciji.app/",layer))]
        missed=[x.ts for x in tp.query("""SELECT ts FROM actual_frame_timeline_slice
          WHERE layer_name LIKE '%com.chaiciji.app/%MainActivity%' AND present_type='Dropped Frame' """.replace("com.chaiciji.app/",layer))]
    for label,duration in windows.items():
        start=int(marks[label]*1e9)
        if reveal:start+=REVEAL_OFFSETS_MS[label]*1_000_000
        stop=start+int(duration*1e9)
        times=[t for t in frames if start<=t<stop]
        if len(times)<10:raise ValueError('No usable trace for '+label)
        deltas=sorted((b-a)/1e6 for a,b in zip(times,times[1:]))
        # Discrete events include intentional rest. A window-wide FPS would confuse
        # idle time with rendering delays, so report intervals and frame count only.
        rate='' if marks.get('scenario')=='interactions' else round(len(times)/duration,2)
        yield (trace.stem,label,start,duration,len(times),rate,
               round(deltas[math.ceil(.95*len(deltas))-1],2),round(max(deltas),2),
               sum(start<=t<stop for t in missed))
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--reveal',action='store_true',help='Only the 800 ms around each pouch opening')
    parser.add_argument('traces',type=Path,nargs='+')
    args=parser.parse_args()
    out=csv.writer(sys.stdout,lineterminator='\n')
    out.writerow('trace phase start_ns seconds displayed_frames fps p95_ms max_ms dropped'.split())
    for file in args.traces:out.writerows(analyze(file,args.reveal))
