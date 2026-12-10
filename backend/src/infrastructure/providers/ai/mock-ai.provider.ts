import { Injectable } from '@nestjs/common';

import type {
  AICompletionRequest,
  AICompletionResponse,
  AIProvider,
} from './ai-provider.js';

@Injectable()
export class MockAIProvider implements AIProvider {
  complete(request: AICompletionRequest): Promise<AICompletionResponse> {
    if (request.mealPhoto) return Promise.resolve({content:JSON.stringify({items:[],note:'Chế độ mô phỏng: không có dịch vụ nhận diện ảnh được gọi. Bạn có thể nhập món thủ công.'}),model:'foundation-mock',provider:'mock'});

    return Promise.resolve({
      content:
        'Mock AI response: no external model was called and no health data left the local application.',
      model: 'foundation-mock',
      provider: 'mock',
    });
  }
}
